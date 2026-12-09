package com.event.backend.modules.checkin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.checkin.dto.CheckinRequest;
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
import java.time.LocalDate;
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

/** ใช้ transaction จริงที่ commit พิสูจน์ว่าสองเครื่องสแกนรหัสเดียวกันพร้อมกันสำเร็จได้เครื่องเดียว */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-", "app.payment-expiry.cron=-", "app.no-show.cron=-"})
class CheckinConcurrencyTest {

    @Autowired
    CheckinService service;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    MailService mailService;

    private final String token = CheckinToken.generate();
    private UserAccount organizer;
    private UserAccount vendor;
    private Event event;
    private EventZone zone;
    private EventBooth booth;
    private Booking booking;

    @BeforeEach
    void commitPaidBooking() {
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            vendor = account(UserAccount.Role.VENDOR);
            event = new Event();
            event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
            event.setStatus(Event.Status.OPEN);
            event.setOrganizer(organizer);
            event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE));
            event.setEndDate(LocalDate.now(BackendApplication.TIME_ZONE));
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
            booking.setStatus(Booking.Status.PAID);
            booking.setSubmittedAt(now.minusDays(3));
            booking.setDecidedAt(now.minusDays(2));
            booking.setCheckinTokenHash(CheckinToken.hash(token));
            entityManager.persist(booking);
        });
    }

    @AfterEach
    void remove() {
        transaction.executeWithoutResult(status -> {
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
    void sameQrScannedByManyDevicesCheckedInOnce() throws Exception {
        List<Callable<String>> task = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            CheckinRequest form = index % 2 == 0 ? new CheckinRequest(token, null)
                    : new CheckinRequest(null, booking.getId());
            task.add(() -> {
                try {
                    service.checkIn(organizer.getId(), event.getId(), form);
                    return "ok";
                } catch (BusinessException error) {
                    return error.getMessage();
                }
            });
        }

        List<String> outcome = runAll(task);

        assertThat(outcome.stream().filter(value -> value.equals("ok")).count()).isEqualTo(1);
        assertThat(outcome.stream().filter(value -> !value.equals("ok"))).allMatch(value -> value.contains("เช็คอินแล้ว"));
        assertThat(jdbc.queryForObject("SELECT checked_in_by FROM booking WHERE id = ?", String.class,
                booking.getId().toString())).isEqualTo(organizer.getId().toString());
    }

    @Test
    void attendanceCountsTheCommittedCheckIn() {
        assertThat(service.attendance(organizer.getId(), event.getId()).checkedIn()).isZero();

        service.checkIn(organizer.getId(), event.getId(), new CheckinRequest(token, null));

        assertThat(service.attendance(organizer.getId(), event.getId()).checkedIn()).isEqualTo(1);
        assertThat(service.attendance(organizer.getId(), event.getId()).total()).isEqualTo(1);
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
        account.setDisplayName("checkin test");
        account.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(account);
        return account;
    }
}
