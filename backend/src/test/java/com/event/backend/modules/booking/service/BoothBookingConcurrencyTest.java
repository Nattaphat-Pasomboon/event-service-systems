package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.dto.BookingRequest;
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
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/** ใช้ transaction จริงที่ commit เพื่อพิสูจน์ว่าสองคนกดบูธเดียวกันพร้อมกัน ล็อกได้คนเดียว อีกคนได้ข้อความปกติ */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
class BoothBookingConcurrencyTest {

    @Autowired
    BoothBookingService service;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EntityManager entityManager;

    private UserAccount organizer;
    private final List<UserAccount> vendorList = new ArrayList<>();
    private Event event;
    private EventZone zone;
    private EventBooth booth;

    @BeforeEach
    void commitEvent() {
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            event = new Event();
            event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
            event.setStatus(Event.Status.OPEN);
            event.setBookingMode(Event.BookingMode.MODE_A);
            event.setOrganizer(organizer);
            event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
            event.setEndDate(event.getStartDate());
            event.setLayoutPublishedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
            entityManager.persist(event);
            zone = new EventZone();
            zone.setEvent(event);
            zone.setName("A");
            zone.setPrice(BigDecimal.TEN);
            entityManager.persist(zone);
            booth = new EventBooth();
            booth.setEvent(event);
            booth.setZone(zone);
            booth.setCode("A01");
            booth.setWidthM(BigDecimal.ONE);
            booth.setDepthM(BigDecimal.ONE);
            entityManager.persist(booth);
            vendorList.add(account(UserAccount.Role.VENDOR));
            vendorList.add(account(UserAccount.Role.VENDOR));
        });
    }

    @AfterEach
    void remove() {
        transaction.executeWithoutResult(status -> {
            for (String delete : List.of("delete from BoothHold h where h.event.id = :id",
                    "delete from BookingPreferredBooth p where p.eventId = :id",
                    "delete from Booking b where b.event.id = :id")) {
                entityManager.createQuery(delete).setParameter("id", event.getId()).executeUpdate();
            }
            entityManager.remove(entityManager.find(EventBooth.class, booth.getId()));
            entityManager.remove(entityManager.find(EventZone.class, zone.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(Event.class, event.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(UserAccount.class, organizer.getId()));
            vendorList.forEach(vendor -> entityManager.remove(entityManager.find(UserAccount.class, vendor.getId())));
        });
    }

    @Test
    void sameBoothIsHeldByOneVendorOnly() throws Exception {
        // หลายรอบ เพราะรอบเดียวสองคำขออาจไม่ได้ชนกันจริง
        for (int round = 0; round < 10; round++) {
            assertThat(race(vendorId -> service.hold(vendorId, event.getId(), booth.getId())))
                    .containsExactlyInAnyOrder("ok", "บูธนี้มีผู้ค้ารายอื่นกำลังทำรายการอยู่");
            transaction.executeWithoutResult(status -> entityManager
                    .createQuery("delete from BoothHold h where h.event.id = :id")
                    .setParameter("id", event.getId())
                    .executeUpdate());
        }
    }

    @Test
    void lastQuotaOfAZoneGoesToOneVendorOnly() throws Exception {
        transaction.executeWithoutResult(status ->
                entityManager.find(Event.class, event.getId()).setBookingMode(Event.BookingMode.MODE_B));
        BookingRequest request = new BookingRequest(null, zone.getId(), List.of(booth.getId()), "อาหาร", null);

        assertThat(race(vendorId -> service.requestZone(vendorId, event.getId(), request)))
                .containsExactlyInAnyOrder("ok", "โซนนี้เต็มแล้ว กรุณาเลือกโซนอื่น");
    }

    private List<String> race(Consumer<UUID> action) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<String>> result = new ArrayList<>();
        for (UserAccount vendor : vendorList) {
            Callable<String> task = () -> {
                start.await();
                try {
                    action.accept(vendor.getId());
                    return "ok";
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
        account.setDisplayName("booth race test");
        account.setCreatedAt(LocalDateTime.now());
        entityManager.persist(account);
        return account;
    }
}
