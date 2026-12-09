package com.event.backend.modules.invoice.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ใช้ transaction จริงที่ commit เพื่อพิสูจน์ว่าเลขใบแจ้งหนี้ไม่ซ้ำไม่ข้ามเมื่อออกพร้อมกัน
 * และการจองเดียวกันออกได้ใบเดียว เลขของปีนี้ถูกคืนค่าเดิมหลังเทสต์ ไม่ทิ้งช่องว่างในฐานข้อมูล
 */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-", "app.payment-expiry.cron=-", "app.no-show.cron=-"})
class InvoiceConcurrencyTest {

    private static final int BOOKING_COUNT = 6;

    @Autowired
    InvoiceService service;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    MailService mailService;

    private final int year = LocalDateTime.now(BackendApplication.TIME_ZONE).getYear();
    private Integer sequenceBefore;
    private UserAccount organizer;
    private final List<UserAccount> vendorList = new ArrayList<>();
    private Event event;
    private EventZone zone;
    private final List<EventBooth> boothList = new ArrayList<>();
    private final List<UUID> bookingId = new ArrayList<>();

    @BeforeEach
    void commitBooking() {
        List<Integer> last = jdbc.queryForList("SELECT last_number FROM invoice_sequence WHERE seq_year = ?",
                Integer.class, year);
        sequenceBefore = last.isEmpty() ? null : last.get(0);
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            event = new Event();
            event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
            event.setStatus(Event.Status.OPEN);
            event.setBookingMode(Event.BookingMode.MODE_A);
            event.setOrganizer(organizer);
            entityManager.persist(event);
            zone = new EventZone();
            zone.setEvent(event);
            zone.setName("A");
            zone.setPrice(BigDecimal.TEN);
            entityManager.persist(zone);
            for (int index = 0; index < BOOKING_COUNT; index++) {
                EventBooth booth = new EventBooth();
                booth.setEvent(event);
                booth.setZone(zone);
                booth.setCode("A0" + index);
                booth.setWidthM(BigDecimal.ONE);
                booth.setDepthM(BigDecimal.ONE);
                entityManager.persist(booth);
                boothList.add(booth);
                UserAccount vendor = account(UserAccount.Role.VENDOR);
                vendorList.add(vendor);
                Booking booking = new Booking();
                booking.setEvent(event);
                booking.setZone(zone);
                booking.setBooth(booth);
                booking.setVendor(vendor);
                booking.setProductCategory("อาหาร");
                booking.setStatus(Booking.Status.AWAITING_PAYMENT);
                booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
                booking.setDecidedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
                entityManager.persist(booking);
                bookingId.add(booking.getId());
            }
        });
    }

    @AfterEach
    void remove() {
        transaction.executeWithoutResult(status -> {
            bookingId.forEach(id -> jdbc.update("DELETE FROM invoice WHERE booking_id = ?", id.toString()));
            bookingId.forEach(id -> entityManager.remove(entityManager.find(Booking.class, id)));
            entityManager.flush();
            boothList.forEach(booth -> entityManager.remove(entityManager.find(EventBooth.class, booth.getId())));
            entityManager.remove(entityManager.find(EventZone.class, zone.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(Event.class, event.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(UserAccount.class, organizer.getId()));
            vendorList.forEach(vendor -> entityManager.remove(entityManager.find(UserAccount.class, vendor.getId())));
        });
        if (sequenceBefore == null) {
            jdbc.update("DELETE FROM invoice_sequence WHERE seq_year = ?", year);
        } else {
            jdbc.update("UPDATE invoice_sequence SET last_number = ? WHERE seq_year = ?", sequenceBefore, year);
        }
    }

    @Test
    void concurrentInvoicesGetDistinctConsecutiveNumbers() throws Exception {
        List<String> outcome = runAll(bookingId);

        assertThat(outcome).hasSize(BOOKING_COUNT).doesNotHaveDuplicates();
        List<Integer> number = outcome.stream()
                .map(value -> Integer.parseInt(value.substring(value.lastIndexOf('-') + 1))).sorted().toList();
        assertThat(number.get(number.size() - 1) - number.get(0)).isEqualTo(BOOKING_COUNT - 1);
        assertThat(outcome).allMatch(value -> value.startsWith("INV-" + year + "-"));
    }

    @Test
    void sameBookingGetsOneInvoiceOnly() throws Exception {
        List<UUID> same = List.of(bookingId.get(0), bookingId.get(0), bookingId.get(0));

        List<String> outcome = runAll(same);

        assertThat(outcome.stream().filter(value -> value.startsWith("INV-")).count()).isEqualTo(1);
        assertThat(outcome.stream().filter(value -> value.equals("การจองนี้ออกใบแจ้งหนี้แล้ว")).count()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM invoice WHERE booking_id = ?", Integer.class,
                bookingId.get(0).toString())).isEqualTo(1);
    }

    /** ผลของแต่ละคำขอ: เลขที่ใบแจ้งหนี้ หรือข้อความที่ถูกปฏิเสธ */
    private List<String> runAll(List<UUID> target) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(target.size());
        List<Future<String>> result = new ArrayList<>();
        for (UUID id : target) {
            Callable<String> task = () -> {
                start.await();
                try {
                    return service.issue(organizer.getId(), id).number();
                } catch (BusinessException error) {
                    return error.getMessage();
                }
            };
            result.add(pool.submit(task));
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
        account.setDisplayName("invoice test");
        account.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(account);
        return account;
    }
}
