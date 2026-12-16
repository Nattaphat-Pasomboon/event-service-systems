package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailService;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.dto.EventCancelResult;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.PaymentFixture;
import com.event.backend.modules.payment.dto.PaymentVerify;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.service.PaymentService;
import com.event.backend.modules.refund.dto.RefundPage;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.service.RefundService;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/** ใช้ MySQL จริงและ commit จริง: ยกเลิกงาน คืนเงิน และการยกเลิกพร้อมกับตรวจสลิป */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
class EventCancellationIntegrationTest {

    @Autowired
    EventCancellationService service;
    @Autowired
    PaymentService paymentService;
    @Autowired
    RefundService refundService;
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

    private final LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
    private final List<UUID> userId = new ArrayList<>();
    private UserAccount organizer;
    private Event event;
    private Booking paid;
    private Booking checking;
    private Booking unpaid;
    private Payment pendingSlip;

    @BeforeEach
    void commitEventWithThreeBookings() {
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            event = new Event();
            event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
            event.setStatus(Event.Status.OPEN);
            event.setOrganizer(organizer);
            event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE));
            event.setEndDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(1));
            entityManager.persist(event);
            EventZone zone = new EventZone();
            zone.setEvent(event);
            zone.setName("A");
            zone.setPrice(new BigDecimal("1500.00"));
            entityManager.persist(zone);

            // จ่ายครบและเช็คอินแล้ว
            paid = booking(zone, "A01", Booking.Status.PAID);
            paid.setCheckedInAt(now);
            paid.setCheckedInBy(organizer);
            paid.setAttendanceStatus(Booking.Attendance.ATTENDED);
            Payment confirmed = payment(invoice(paid), "1500.00");
            confirmed.setStatus(Payment.Status.CONFIRMED);
            confirmed.setVerifiedAmount(new BigDecimal("1500.00"));
            confirmed.setReviewedAt(now);
            confirmed.setReviewedBy(organizer);
            // ส่งสลิปแล้วรอตรวจ
            checking = booking(zone, "A02", Booking.Status.AWAITING_PAYMENT);
            pendingSlip = payment(invoice(checking), "1500.00");
            // ยังไม่จ่าย
            unpaid = booking(zone, "A03", Booking.Status.AWAITING_PAYMENT);
        });
    }

    @AfterEach
    void remove() {
        String eventId = event.getId().toString();
        String ofEvent = "(SELECT id FROM booking WHERE event_id = ?)";
        jdbc.update("DELETE FROM refund WHERE booking_id IN " + ofEvent, eventId);
        jdbc.update("DELETE FROM payment WHERE invoice_id IN (SELECT id FROM invoice WHERE booking_id IN "
                + ofEvent + ")", eventId);
        jdbc.update("DELETE FROM invoice WHERE booking_id IN " + ofEvent, eventId);
        jdbc.update("DELETE FROM booking WHERE event_id = ?", eventId);
        jdbc.update("DELETE FROM event_booth WHERE event_id = ?", eventId);
        jdbc.update("DELETE FROM event_zone WHERE event_id = ?", eventId);
        // การยกเลิกบันทึก audit_log ของงานนี้ ต้องลบก่อนลบบัญชีผู้จัดงาน
        jdbc.update("DELETE FROM audit_log WHERE target_id = ?", eventId);
        jdbc.update("DELETE FROM event WHERE id = ?", eventId);
        for (UUID id : userId) {
            jdbc.update("DELETE FROM user_account WHERE id = ?", id.toString());
        }
    }

    @Test
    void cancellationCommitsBookingsAndRefundsAndKeepsHistory() {
        EventCancelResult result = service.cancel(organizer.getId(), event.getId(), "น้ำท่วม");

        assertThat(result.cancelledBooking()).isEqualTo(3);
        assertThat(result.refundCount()).isEqualTo(2);
        assertThat(result.refundTotal()).isEqualByComparingTo("3000.00");
        Map<String, Object> row = jdbc.queryForMap("SELECT status, cancel_reason, cancelled_at FROM event WHERE id = ?",
                event.getId().toString());
        assertThat(row.get("status")).isEqualTo("CANCELLED");
        assertThat(row.get("cancel_reason")).isEqualTo("น้ำท่วม");
        assertThat(row.get("cancelled_at")).isNotNull();
        assertThat(jdbc.queryForList("SELECT DISTINCT status FROM booking WHERE event_id = ?", String.class,
                event.getId().toString())).containsExactly("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT checked_in_at IS NOT NULL FROM booking WHERE id = ?", Boolean.class,
                paid.getId().toString())).isTrue();

        RefundPage page = refundService.list(organizer.getId(), Refund.Status.PENDING, event.getId(), 0, 20);
        assertThat(page.totalElement()).isEqualTo(2);
        assertThat(page.itemList()).extracting(item -> item.unverifiedAmount().intValue())
                .containsExactlyInAnyOrder(0, 1500);
        assertThat(refundService.list(UUID.randomUUID(), null, null, 0, 20).totalElement()).isZero();
        assertThat(refundService.listForVendor(paid.getVendor().getId(), null, 0, 20).totalElement()).isEqualTo(1);
        assertThat(refundService.listForVendor(unpaid.getVendor().getId(), null, 0, 20).totalElement()).isZero();
        // สลิปของการจองที่ยกเลิกแล้วไม่อยู่ในรายการรอตรวจ แต่ยังอยู่ในประวัติทั้งหมด
        assertThat(paymentService.list(organizer.getId(), Payment.Status.PENDING, 0, 20).totalElement()).isZero();
        assertThat(paymentService.list(organizer.getId(), null, 0, 20).totalElement()).isEqualTo(2);

        assertThatThrownBy(() -> service.cancel(organizer.getId(), event.getId(), "อีกครั้ง"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void everyVendorIsMailedOutsideTheRequestThread() {
        List<String> thread = new CopyOnWriteArrayList<>();
        doAnswer(call -> thread.add(Thread.currentThread().getName()))
                .when(mailService).sendHtml(anyString(), anyString(), anyString(), anyString());

        service.cancel(organizer.getId(), event.getId(), "น้ำท่วม");

        verify(mailService, timeout(5000).times(3)).sendHtml(anyString(), anyString(), anyString(), anyString());
        assertThat(thread).hasSize(3).doesNotContain(Thread.currentThread().getName());
    }

    @Test
    void recordedRefundPassesDatabaseRulesAndCannotRepeat() {
        service.cancel(organizer.getId(), event.getId(), "น้ำท่วม");
        UUID refundId = refundService.list(organizer.getId(), null, null, 0, 20).itemList().get(0).id();
        MockMultipartFile slip = new MockMultipartFile("file", "s.png", "image/png", PaymentFixture.PNG);

        assertThat(refundService.complete(organizer.getId(), refundId, slip, null).status())
                .isEqualTo(Refund.Status.REFUNDED);
        assertThatThrownBy(() -> refundService.complete(organizer.getId(), refundId, slip, null))
                .isInstanceOf(BusinessException.class);
        assertThat(refundService.list(organizer.getId(), Refund.Status.REFUNDED, null, 0, 20).totalElement())
                .isEqualTo(1);
    }

    @Test
    void verifyingSlipWhileCancellingNeverLosesTheMoney() throws Exception {
        List<Callable<String>> task = new ArrayList<>();
        task.add(() -> {
            service.cancel(organizer.getId(), event.getId(), "น้ำท่วม");
            return "cancel";
        });
        task.add(() -> {
            try {
                paymentService.verify(organizer.getId(), pendingSlip.getId(),
                        new PaymentVerify(PaymentVerify.Decision.CONFIRM, null, null));
                return "verified";
            } catch (BusinessException error) {
                return "rejected";
            }
        });

        runAll(task);

        assertThat(jdbc.queryForObject("SELECT status FROM booking WHERE id = ?", String.class,
                checking.getId().toString())).isEqualTo("CANCELLED");
        Map<String, Object> refund = jdbc.queryForMap("SELECT amount, unverified_amount FROM refund WHERE booking_id = ?",
                checking.getId().toString());
        String slip = jdbc.queryForObject("SELECT status FROM payment WHERE id = ?", String.class,
                pendingSlip.getId().toString());
        assertThat((BigDecimal) refund.get("amount")).isEqualByComparingTo("1500.00");
        // ตรวจทันก่อนยกเลิกคือยอดตรวจแล้ว ไม่ทันคือยอดยังไม่ตรวจ
        assertThat((BigDecimal) refund.get("unverified_amount"))
                .isEqualByComparingTo("CONFIRMED".equals(slip) ? "0" : "1500.00");
    }

    private Booking booking(EventZone zone, String code, Booking.Status status) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        entityManager.persist(booth);
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setVendor(account(UserAccount.Role.VENDOR));
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(now.minusDays(3));
        booking.setDecidedAt(now.minusDays(2));
        entityManager.persist(booking);
        return booking;
    }

    private Invoice invoice(Booking booking) {
        Invoice invoice = PaymentFixture.invoiceOf(booking, now.plusDays(2));
        invoice.setId(null);
        invoice.setNumber("INV-9" + UUID.randomUUID().toString().substring(0, 15));
        entityManager.persist(invoice);
        return invoice;
    }

    private Payment payment(Invoice invoice, String amount) {
        Payment payment = PaymentFixture.pending(invoice, 1, amount, now.minusHours(2));
        payment.setId(null);
        entityManager.persist(payment);
        return payment;
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("cancel test");
        account.setCreatedAt(now);
        entityManager.persist(account);
        userId.add(account.getId());
        return account;
    }

    private <T> void runAll(List<Callable<T>> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(task.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<T>> future = new ArrayList<>();
            for (Callable<T> work : task) {
                future.add(pool.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            for (Future<T> item : future) {
                item.get();
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
