package com.event.backend.modules.booking.service;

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

/** ใช้ transaction จริงที่ commit เพื่อพิสูจน์ว่าสองคำขอจัดบูธเดียวกันพร้อมกัน สำเร็จได้รายการเดียว */
@SpringBootTest(properties = "app.booking-review.cron=-")
class BookingAllocationConcurrencyTest {

    @Autowired
    BookingAllocationService service;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EntityManager entityManager;
    @MockitoBean
    MailService mailService;

    private UserAccount organizer;
    private final List<UserAccount> vendorList = new ArrayList<>();
    private Event event;
    private EventZone zone;
    private EventBooth booth;
    private final List<UUID> bookingId = new ArrayList<>();

    @BeforeEach
    void commitBooking() {
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            event = new Event();
            event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
            event.setStatus(Event.Status.OPEN);
            event.setBookingMode(Event.BookingMode.MODE_B);
            event.setOrganizer(organizer);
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
            for (int index = 0; index < 2; index++) {
                UserAccount vendor = account(UserAccount.Role.VENDOR);
                vendorList.add(vendor);
                Booking booking = new Booking();
                booking.setEvent(event);
                booking.setZone(zone);
                booking.setVendor(vendor);
                booking.setProductCategory("อาหาร");
                booking.setStatus(Booking.Status.AWAITING_PAYMENT);
                booking.setSubmittedAt(LocalDateTime.now());
                entityManager.persist(booking);
                bookingId.add(booking.getId());
            }
        });
    }

    @AfterEach
    void remove() {
        transaction.executeWithoutResult(status -> {
            bookingId.forEach(id -> entityManager.remove(entityManager.find(Booking.class, id)));
            entityManager.flush();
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
    void sameBoothGoesToOneBookingOnly() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<String>> result = new ArrayList<>();
        for (UUID id : bookingId) {
            Callable<String> task = () -> {
                start.await();
                try {
                    service.allocate(organizer.getId(), id, booth.getId());
                    return "allocated";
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

        assertThat(outcome).containsExactlyInAnyOrder("allocated", "บูธนี้มีการจองอื่นถืออยู่แล้ว");
        long holder = bookingId.stream()
                .filter(id -> transaction.execute(status -> entityManager.find(Booking.class, id).getBooth() != null))
                .count();
        assertThat(holder).isEqualTo(1);
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("allocation test");
        account.setCreatedAt(LocalDateTime.now());
        entityManager.persist(account);
        return account;
    }
}
