package com.event.backend.modules.checkin.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.checkin.dto.CheckinTokenView;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class CheckinTokenIntegrationTest {

    @Autowired
    CheckinTokenService service;
    @Autowired
    BookingRepository bookingRepository;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    @Test
    void onlyTheNewCodeFindsTheBookingAfterReissue() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานเช็คอิน");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
        event.setEndDate(event.getStartDate());
        event.setStatus(Event.Status.OPEN);
        entityManager.persist(event);
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode("A1");
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        entityManager.persist(booth);
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setVendor(vendor);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setProductCategory("อาหาร");
        booking.setStatus(Booking.Status.PAID);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        booking.setDecidedAt(booking.getSubmittedAt());
        String oldToken = CheckinToken.generate();
        booking.setCheckinTokenHash(CheckinToken.hash(oldToken));
        entityManager.persist(booking);
        entityManager.flush();

        CheckinTokenView view = service.issue(vendor.getId(), booking.getId());
        entityManager.flush();

        assertThat(bookingRepository.findIdByCheckinTokenHash(CheckinToken.hash(view.token()), event.getId()))
                .contains(booking.getId());
        assertThat(bookingRepository.findIdByCheckinTokenHash(CheckinToken.hash(oldToken), event.getId()))
                .isEmpty();
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
