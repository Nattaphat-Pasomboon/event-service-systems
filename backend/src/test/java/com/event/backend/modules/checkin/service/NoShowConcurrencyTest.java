package com.event.backend.modules.checkin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.penalty.dto.BookingAppealForm;
import com.event.backend.modules.penalty.service.BookingAppealService;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
 * transaction จริงที่ commit พิสูจน์ว่า job No-show หลายตัว ผู้จัดงานที่แก้สถานะ และการยื่นอุทธรณ์พร้อมกัน
 * ทำให้ตัวนับ บทลงโทษ และอุทธรณ์ที่รอพิจารณาไม่เพี้ยน
 */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-"})
class NoShowConcurrencyTest {

    @Autowired
    NoShowJob job;
    @Autowired
    AttendanceService attendanceService;
    @Autowired
    BookingAppealService appealService;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    MailService mailService;

    private final List<UUID> bookingId = new ArrayList<>();
    private final List<UUID> eventId = new ArrayList<>();
    private final List<UUID> userId = new ArrayList<>();
    private UserAccount organizer;
    private UserAccount vendor;

    @BeforeEach
    void commitThreePaidBookingsOfOneVendor() {
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            vendor = account(UserAccount.Role.VENDOR);
            for (int index = 0; index < 3; index++) {
                Event event = new Event();
                event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
                event.setStatus(Event.Status.OPEN);
                event.setOrganizer(organizer);
                event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE));
                event.setEndDate(LocalDate.now(BackendApplication.TIME_ZONE));
                event.setOpenTime(LocalTime.MIDNIGHT);
                entityManager.persist(event);
                EventZone zone = new EventZone();
                zone.setEvent(event);
                zone.setName("A");
                zone.setPrice(new BigDecimal("1500.00"));
                entityManager.persist(zone);
                EventBooth booth = new EventBooth();
                booth.setEvent(event);
                booth.setZone(zone);
                booth.setCode("A01");
                booth.setWidthM(BigDecimal.ONE);
                booth.setDepthM(BigDecimal.ONE);
                entityManager.persist(booth);
                Booking booking = new Booking();
                booking.setEvent(event);
                booking.setZone(zone);
                booking.setBooth(booth);
                booking.setVendor(vendor);
                booking.setProductCategory("อาหาร");
                booking.setStatus(Booking.Status.PAID);
                booking.setSubmittedAt(now.minusDays(3));
                booking.setDecidedAt(now.minusDays(2));
                entityManager.persist(booking);
                eventId.add(event.getId());
                bookingId.add(booking.getId());
            }
        });
    }

    @AfterEach
    void remove() {
        jdbc.update("DELETE FROM booking_appeal WHERE vendor_id = ?", vendor.getId().toString());
        jdbc.update("DELETE FROM vendor_penalty WHERE vendor_id = ?", vendor.getId().toString());
        for (UUID id : bookingId) {
            jdbc.update("DELETE FROM booking WHERE id = ?", id.toString());
        }
        for (UUID id : eventId) {
            jdbc.update("DELETE FROM event_booth WHERE event_id = ?", id.toString());
            jdbc.update("DELETE FROM event_zone WHERE event_id = ?", id.toString());
            jdbc.update("DELETE FROM event WHERE id = ?", id.toString());
        }
        for (UUID id : userId) {
            jdbc.update("DELETE FROM user_account WHERE id = ?", id.toString());
        }
    }

    @Test
    void manyJobsAtOnceMarkEachBookingOnceAndBanTheVendorOnce() throws Exception {
        LocalDateTime later = LocalDateTime.now(BackendApplication.TIME_ZONE).plusMinutes(1);
        List<Callable<String>> task = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            task.add(() -> {
                job.process(later);
                return "ok";
            });
        }

        runAll(task);

        assertThat(noShowRow()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT status FROM vendor_penalty WHERE vendor_id = ?", String.class,
                vendor.getId().toString())).isEqualTo("BANNED");
        assertThat(jdbc.queryForObject("SELECT no_show_count FROM vendor_penalty WHERE vendor_id = ?", Integer.class,
                vendor.getId().toString())).isEqualTo(3);
    }

    @Test
    void organizerFlippingStatusWhileJobRunsKeepsCounterEqualToRows() throws Exception {
        LocalDateTime later = LocalDateTime.now(BackendApplication.TIME_ZONE).plusMinutes(1);
        for (int round = 0; round < 3; round++) {
            List<Callable<String>> task = new ArrayList<>();
            task.add(() -> {
                job.process(later);
                return "job";
            });
            for (UUID booking : bookingId) {
                task.add(() -> {
                    try {
                        attendanceService.mark(organizer.getId(), eventId.get(bookingId.indexOf(booking)), booking,
                                Booking.Attendance.EXCUSED);
                    } catch (BusinessException ignored) {
                        // อีกฝั่งตัดสินไปก่อน ถือว่าถูกต้อง
                    }
                    return "mark";
                });
            }
            runAll(task);

            // ไม่มีแถวบทลงโทษแปลว่ายังไม่มีใครถูกมาร์ค No-show เลย ซึ่งเท่ากับ 0
            List<Integer> counted = jdbc.queryForList("SELECT no_show_count FROM vendor_penalty WHERE vendor_id = ?",
                    Integer.class, vendor.getId().toString());
            assertThat(counted.isEmpty() ? 0 : counted.get(0)).isEqualTo(noShowRow());
            for (UUID booking : bookingId) {
                jdbc.update("UPDATE booking SET attendance_status = NULL, no_show_at = NULL WHERE id = ?",
                        booking.toString());
            }
            transaction.executeWithoutResult(status -> {
                jdbc.update("UPDATE vendor_penalty SET no_show_count = 0, status = 'ACTIVE', banned_until = NULL, "
                        + "appeal_cleared = 0 WHERE vendor_id = ?", vendor.getId().toString());
            });
        }
    }

    @Test
    void manyAppealsAtOnceLeaveExactlyOnePending() throws Exception {
        jdbc.update("INSERT INTO vendor_penalty (vendor_id, no_show_count, status, appeal_cleared, counted_since, "
                + "updated_at) VALUES (?, 2, 'APPEAL_REQUIRED', 0, '1970-01-01', NOW(6))", vendor.getId().toString());
        List<Callable<String>> task = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            task.add(() -> {
                try {
                    appealService.submit(vendor.getId(), new BookingAppealForm("ขอสิทธิ์คืน"));
                    return "ok";
                } catch (BusinessException error) {
                    return error.getMessage();
                }
            });
        }

        List<String> outcome = runAll(task);

        assertThat(outcome.stream().filter(value -> value.equals("ok")).count()).isEqualTo(1);
        assertThat(outcome.stream().filter(value -> !value.equals("ok"))).allMatch(value -> value.contains("รอพิจารณา"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM booking_appeal WHERE vendor_id = ? AND status = 'PENDING'",
                Integer.class, vendor.getId().toString())).isEqualTo(1);
    }

    private int noShowRow() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM booking WHERE vendor_id = ? "
                + "AND attendance_status = 'NO_SHOW'", Integer.class, vendor.getId().toString());
        return count == null ? 0 : count;
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("no-show test");
        account.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(account);
        userId.add(account.getId());
        return account;
    }

    private <T> List<T> runAll(List<Callable<T>> task) throws Exception {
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
            List<T> outcome = new ArrayList<>();
            for (Future<T> item : future) {
                outcome.add(item.get());
            }
            return outcome;
        } finally {
            pool.shutdownNow();
        }
    }
}
