package com.event.backend.modules.payment.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailService;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.dto.PaymentVerify;
import com.event.backend.modules.payment.dto.PaymentView;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.event.backend.modules.payment.PaymentFixture.PNG;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * ใช้ transaction จริงที่ commit เพื่อพิสูจน์ว่าสลิปที่ส่งหรือตรวจพร้อมกันไม่ซ้ำและไม่ติดกัน
 * และวงจรส่งสลิปครบ 3 ครั้งยกเลิกการจองจริงบน MySQL ข้อมูลทดสอบถูกลบหลังจบแต่ละข้อ
 */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-", "app.payment-expiry.cron=-", "app.no-show.cron=-"})
class PaymentConcurrencyTest {

    @Autowired
    PaymentService service;
    @Autowired
    PaymentExpiryJob expiryJob;
    @Autowired
    com.event.backend.modules.payment.repository.PaymentRepository paymentRepository;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    MailService mailService;
    @MockitoBean
    EncryptedFileStore fileStore;

    private UserAccount organizer;
    private UserAccount vendor;
    private Event event;
    private EventZone zone;
    private EventBooth booth;
    private Booking booking;
    private Invoice invoice;

    @BeforeEach
    void commitInvoice() {
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            vendor = account(UserAccount.Role.VENDOR);
            event = new Event();
            event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
            event.setStatus(Event.Status.OPEN);
            event.setBookingMode(Event.BookingMode.MODE_A);
            event.setOrganizer(organizer);
            entityManager.persist(event);
            zone = new EventZone();
            zone.setEvent(event);
            zone.setName("A");
            zone.setPrice(new BigDecimal("1500.00"));
            entityManager.persist(zone);
            booth = new EventBooth();
            booth.setEvent(event);
            booth.setZone(zone);
            booth.setCode("A01");
            booth.setWidthM(BigDecimal.ONE);
            booth.setDepthM(BigDecimal.ONE);
            entityManager.persist(booth);
            booking = new Booking();
            booking.setEvent(event);
            booking.setZone(zone);
            booking.setBooth(booth);
            booking.setVendor(vendor);
            booking.setProductCategory("อาหาร");
            booking.setStatus(Booking.Status.AWAITING_PAYMENT);
            booking.setSubmittedAt(now.minusDays(1));
            booking.setDecidedAt(now);
            entityManager.persist(booking);
            invoice = new Invoice();
            invoice.setNumber("INV-9" + UUID.randomUUID().toString().substring(0, 15));
            invoice.setBooking(booking);
            invoice.setIssuedBy(Invoice.IssuedBy.ORGANIZER);
            invoice.setIssuedAt(now);
            invoice.setDueAt(now.plusDays(5));
            invoice.setSubtotal(new BigDecimal("1500.00"));
            invoice.setVatRate(BigDecimal.ZERO);
            invoice.setVatAmount(BigDecimal.ZERO);
            invoice.setTotal(new BigDecimal("1500.00"));
            entityManager.persist(invoice);
        });
    }

    @AfterEach
    void remove() {
        transaction.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM payment WHERE invoice_id = ?", invoice.getId().toString());
            jdbc.update("DELETE FROM invoice WHERE id = ?", invoice.getId().toString());
            entityManager.remove(entityManager.find(Booking.class, booking.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(EventBooth.class, booth.getId()));
            entityManager.remove(entityManager.find(EventZone.class, zone.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(Event.class, event.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(UserAccount.class, organizer.getId()));
            entityManager.remove(entityManager.find(UserAccount.class, vendor.getId()));
        });
    }

    @Test
    void slipsSentAtTheSameTimeLeaveExactlyOneWaiting() throws Exception {
        List<Callable<String>> task = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            task.add(() -> submit());
        }

        List<String> outcome = runAll(task);

        assertThat(outcome.stream().filter(value -> value.equals("ok")).count()).isEqualTo(1);
        assertThat(outcome.stream().filter(value -> !value.equals("ok")))
                .allMatch(value -> value.contains("รอผู้จัดงานตรวจ") || value.contains("พร้อมกัน"));
        assertThat(count("SELECT COUNT(*) FROM payment WHERE invoice_id = ?")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE invoice_id = ? AND status = 'PENDING'")).isEqualTo(1);
    }

    @Test
    void sameSlipConfirmedAtTheSameTimeIsConfirmedOnce() throws Exception {
        UUID payment = submittedPayment();
        List<Callable<String>> task = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            task.add(() -> verify(payment, PaymentVerify.Decision.CONFIRM, null));
        }

        List<String> outcome = runAll(task);

        assertThat(outcome.stream().filter(value -> value.equals("ok")).count()).isEqualTo(1);
        assertThat(outcome.stream().filter(value -> !value.equals("ok"))).allMatch(value -> value.contains("ตรวจแล้ว")
                || value.contains("ไม่ได้อยู่ในสถานะรอชำระเงิน") || value.contains("ชำระเงินแล้ว"));
        assertThat(bookingStatus()).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("SELECT status FROM payment WHERE id = ?", String.class, payment.toString()))
                .isEqualTo("CONFIRMED");
    }

    @Test
    void rejectingWhileVendorResubmitsNeverBreaksTheRules() throws Exception {
        UUID payment = submittedPayment();
        List<Callable<String>> task = List.of(
                () -> verify(payment, PaymentVerify.Decision.REJECT, "รูปไม่ชัด"),
                () -> submit(), () -> submit());

        List<String> outcome = runAll(task);

        // ไม่มีงานไหนค้างหรือตายด้วย deadlock และตัวผลสุดท้ายยังตามกติกา
        assertThat(outcome.get(0)).isEqualTo("ok");
        // ถ้าสลิปใหม่เข้าก่อนการปฏิเสธเสร็จจะถูกปฏิเสธว่ายังมีสลิปรอตรวจ ถ้าเข้าหลังจะได้ใบที่สองหนึ่งใบเท่านั้น
        int total = count("SELECT COUNT(*) FROM payment WHERE invoice_id = ?");
        assertThat(total).isBetween(1, 2);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE invoice_id = ? AND status = 'PENDING'"))
                .isEqualTo(total - 1);
        assertThat(bookingStatus()).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void threeRejectedSlipsCancelBookingAndFreeTheBooth() {
        for (int attempt = 1; attempt <= 3; attempt++) {
            UUID payment = submittedPayment();
            PaymentView view = service.verify(organizer.getId(), payment,
                    new PaymentVerify(PaymentVerify.Decision.REJECT, "ยอดไม่ตรง", null));
            assertThat(view.attemptNo()).isEqualTo(attempt);
            assertThat(view.bookingStatus()).isEqualTo(attempt < 3 ? Booking.Status.AWAITING_PAYMENT
                    : Booking.Status.CANCELLED);
        }

        assertThat(bookingStatus()).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT reason FROM booking WHERE id = ?", String.class,
                booking.getId().toString())).isEqualTo(PaymentService.CANCEL_ATTEMPT);
        // สถานะ CANCELLED ไม่ถือบูธแล้ว คอลัมน์คำนวณของ unique key จึงเป็น NULL
        assertThat(jdbc.queryForObject("SELECT open_booth_id FROM booking WHERE id = ?", String.class,
                booking.getId().toString())).isNull();
    }

    @Test
    void confirmingTopUpAfterPartialRejectionPaysTheBooking() {
        UUID first = submittedPayment("1000.00");
        service.verify(organizer.getId(), first,
                new PaymentVerify(PaymentVerify.Decision.REJECT, "โอนไม่ครบ", new BigDecimal("1000.00")));
        UUID second = submittedPayment("500.00");

        PaymentView view = service.verify(organizer.getId(), second,
                new PaymentVerify(PaymentVerify.Decision.CONFIRM, null, null));

        assertThat(view.paidAmount()).isEqualByComparingTo("1500.00");
        assertThat(bookingStatus()).isEqualTo("PAID");
    }

    @Test
    void reminderQueryOnlyReturnsSlipsOfBookingsStillAwaitingPaymentInLiveEvents() {
        UUID slip = submittedPayment();
        LocalDateTime later = LocalDateTime.now(BackendApplication.TIME_ZONE).plusDays(5);

        assertThat(paymentRepository.findIdAwaitingReviewAlert(com.event.backend.modules.payment.entity.Payment.Status.PENDING, later, PaymentRules.PAYABLE))
                .contains(slip);

        jdbc.update("UPDATE event SET status = 'COMPLETED' WHERE id = ?", event.getId().toString());

        assertThat(paymentRepository.findIdAwaitingReviewAlert(com.event.backend.modules.payment.entity.Payment.Status.PENDING, later, PaymentRules.PAYABLE))
                .doesNotContain(slip);
    }

    @Test
    void expiryJobExpiresOverdueBookingThroughTheRealBeans() {
        expiryJob.process(LocalDateTime.now(BackendApplication.TIME_ZONE).plusDays(10));

        assertThat(bookingStatus()).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("SELECT reason FROM booking WHERE id = ?", String.class,
                booking.getId().toString())).isEqualTo(PaymentService.CANCEL_EXPIRED);
    }

    @Test
    void expiryJobLeavesWaitingSlipAlone() {
        submittedPayment();

        expiryJob.process(LocalDateTime.now(BackendApplication.TIME_ZONE).plusDays(10));

        assertThat(bookingStatus()).isEqualTo("AWAITING_PAYMENT");
    }

    // ---------- helper ----------

    private String submit() {
        try {
            service.submit(vendor.getId(), invoice.getId(), new BigDecimal("1500.00"),
                    new MockMultipartFile("file", "slip.png", "image/png", PNG));
            return "ok";
        } catch (BusinessException error) {
            return error.getMessage();
        }
    }

    private String verify(UUID payment, PaymentVerify.Decision decision, String reason) {
        try {
            service.verify(organizer.getId(), payment, new PaymentVerify(decision, reason, null));
            return "ok";
        } catch (BusinessException error) {
            return error.getMessage();
        }
    }

    private UUID submittedPayment() {
        return submittedPayment("1500.00");
    }

    private UUID submittedPayment(String amount) {
        service.submit(vendor.getId(), invoice.getId(), new BigDecimal(amount),
                new MockMultipartFile("file", "slip.png", "image/png", PNG));
        return UUID.fromString(jdbc.queryForObject(
                "SELECT id FROM payment WHERE invoice_id = ? AND status = 'PENDING'", String.class,
                invoice.getId().toString()));
    }

    private String bookingStatus() {
        return jdbc.queryForObject("SELECT status FROM booking WHERE id = ?", String.class,
                booking.getId().toString());
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class, invoice.getId().toString());
    }

    private List<String> runAll(List<Callable<String>> task) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(task.size());
        List<Future<String>> result = new ArrayList<>();
        for (Callable<String> item : task) {
            result.add(pool.submit(() -> {
                start.await();
                return item.call();
            }));
        }
        start.countDown();
        List<String> outcome = new ArrayList<>();
        for (Future<String> future : result) {
            outcome.add(future.get());
        }
        pool.shutdown();
        return outcome;
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("payment test");
        account.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(account);
        return account;
    }
}
