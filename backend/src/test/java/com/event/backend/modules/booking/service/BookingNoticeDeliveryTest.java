package com.event.backend.modules.booking.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

/**
 * ใช้ transaction จริงที่ commit เพื่อพิสูจน์ว่าอีเมลหลัง commit และการ rollback ทำงาน
 * วันที่ย้อนไปปี 2000 job จึงหยิบเฉพาะข้อมูลของเทสต์ ไม่แตะการจองอื่นในฐานข้อมูล
 */
@SpringBootTest(properties = "app.booking-review.cron=-")
class BookingNoticeDeliveryTest {

    private static final LocalDateTime SUBMITTED = LocalDateTime.of(2000, 1, 3, 10, 0);

    @Autowired
    BookingReviewJob job;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EntityManager entityManager;
    @MockitoBean
    MailService mailService;

    private UserAccount organizer;
    private UserAccount vendor;
    private Event event;
    private EventZone zone;
    private UUID bookingId;

    @BeforeEach
    void commitBooking() {
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            vendor = account(UserAccount.Role.VENDOR);
            event = new Event();
            event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
            event.setStatus(Event.Status.OPEN);
            event.setOrganizer(organizer);
            entityManager.persist(event);
            zone = new EventZone();
            zone.setEvent(event);
            zone.setName("A");
            zone.setPrice(BigDecimal.TEN);
            entityManager.persist(zone);
            Booking booking = new Booking();
            booking.setEvent(event);
            booking.setZone(zone);
            booking.setVendor(vendor);
            booking.setProductCategory("อาหาร");
            booking.setSubmittedAt(SUBMITTED);
            entityManager.persist(booking);
            bookingId = booking.getId();
        });
    }

    @AfterEach
    void remove() {
        transaction.executeWithoutResult(status -> {
            entityManager.remove(entityManager.find(Booking.class, bookingId));
            entityManager.flush();
            entityManager.remove(entityManager.find(EventZone.class, zone.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(Event.class, event.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(UserAccount.class, organizer.getId()));
            entityManager.remove(entityManager.find(UserAccount.class, vendor.getId()));
        });
    }

    @Test
    void warningIsRetriedThenCancellationReachesVendor() {
        doThrow(new MailSendException("smtp down")).when(mailService)
                .sendHtml(anyString(), anyString(), anyString(), anyString());
        job.review(SUBMITTED.plusDays(3));
        assertThat(stored().getRemindedAt()).isNull();
        assertThat(stored().getWarningFailedAt()).isEqualTo(SUBMITTED.plusDays(3));

        reset(mailService);
        job.review(SUBMITTED.plusDays(4));
        assertThat(stored().getRemindedAt()).isEqualTo(SUBMITTED.plusDays(4));
        verify(mailService).sendHtml(eq(organizer.getEmail()), anyString(), anyString(), anyString());

        job.review(SUBMITTED.plusDays(8));
        assertThat(stored().getStatus()).isEqualTo(Booking.Status.CANCELLED);
        verify(mailService).sendHtml(eq(vendor.getEmail()), anyString(), anyString(), anyString());
    }

    private Booking stored() {
        return transaction.execute(status -> entityManager.find(Booking.class, bookingId));
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("delivery test");
        account.setCreatedAt(SUBMITTED);
        entityManager.persist(account);
        return account;
    }
}
