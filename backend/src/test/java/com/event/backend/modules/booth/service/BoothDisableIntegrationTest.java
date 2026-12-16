package com.event.backend.modules.booth.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booth.dto.BoothUpdate;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class BoothDisableIntegrationTest {

    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EventBoothService boothService;

    @Test
    void aBoothWithAnOpenBookingCannotBeDisabledUntilTheBookingIsCleared() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานปิดบูธ");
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
        Booking booking = booking(event, zone, booth, vendor, Booking.Status.PENDING_APPROVAL);
        entityManager.flush();
        BoothUpdate disable = new BoothUpdate(null, null, null, null, null, null, EventBooth.Status.DISABLED);

        assertThatThrownBy(() -> boothService.update(organizer.getId(), event.getId(), booth.getId(), disable))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ต้องจัดการการจองก่อน");

        booking.setStatus(Booking.Status.CANCELLED);
        entityManager.flush();
        boothService.update(organizer.getId(), event.getId(), booth.getId(), disable);
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT status FROM event_booth WHERE id = ?", String.class,
                booth.getId().toString())).isEqualTo("DISABLED");
    }

    @Test
    void zoneRequestWithoutABoothBlocksDisablingTheLastFreeBooth() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานโซนปิดบูธ");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_B);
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
        Booking booking = booking(event, zone, null, vendor, Booking.Status.AWAITING_PAYMENT);
        entityManager.flush();
        BoothUpdate disable = new BoothUpdate(null, null, null, null, null, null, EventBooth.Status.DISABLED);

        assertThatThrownBy(() -> boothService.update(organizer.getId(), event.getId(), booth.getId(), disable))
                .isInstanceOf(BusinessException.class).hasMessageContaining("บูธที่เหลือในโซนไม่พอ");

        booking.setStatus(Booking.Status.CANCELLED);
        entityManager.flush();
        boothService.update(organizer.getId(), event.getId(), booth.getId(), disable);
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT status FROM event_booth WHERE id = ?", String.class,
                booth.getId().toString())).isEqualTo("DISABLED");
    }

    private Booking booking(Event event, EventZone zone, EventBooth booth, UserAccount vendor,
                            Booking.Status status) {
        Booking booking = new Booking();
        booking.setEvent(entityManager.find(Event.class, event.getId()));
        booking.setVendor(vendor);
        booking.setZone(entityManager.find(EventZone.class, zone.getId()));
        booking.setBooth(booth);
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        booking.setDecidedAt(booking.getSubmittedAt());
        entityManager.persist(booking);
        return booking;
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
