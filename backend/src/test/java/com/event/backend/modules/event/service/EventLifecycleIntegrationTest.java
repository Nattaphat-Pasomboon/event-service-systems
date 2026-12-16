package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class EventLifecycleIntegrationTest {

    @Autowired
    EventLifecycleJob job;
    @Autowired
    EventLifecycleService service;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void jobMovesEventsByDateAndEveryChangeIsAudited() {
        LocalDate today = LocalDate.now(BackendApplication.TIME_ZONE);
        UserAccount organizer = organizer();
        Event future = event(organizer, Event.Status.OPEN, today.plusDays(3), today.plusDays(4));
        Event started = event(organizer, Event.Status.OPEN, today, today.plusDays(1));
        Event forgotten = event(organizer, Event.Status.OPEN, today.minusDays(5), today.minusDays(3));
        Event ended = event(organizer, Event.Status.CLOSED, today.minusDays(5), today.minusDays(1));
        Event running = event(organizer, Event.Status.CLOSED, today.minusDays(1), today);
        Event draft = event(organizer, Event.Status.DRAFT, today.minusDays(9), today.minusDays(8));
        entityManager.flush();

        job.advance(today);
        entityManager.flush();
        entityManager.clear();

        assertThat(statusOf(future)).isEqualTo(Event.Status.OPEN);
        assertThat(statusOf(started)).isEqualTo(Event.Status.CLOSED);
        assertThat(statusOf(forgotten)).isEqualTo(Event.Status.COMPLETED);
        assertThat(statusOf(ended)).isEqualTo(Event.Status.COMPLETED);
        assertThat(statusOf(running)).isEqualTo(Event.Status.CLOSED);
        assertThat(statusOf(draft)).isEqualTo(Event.Status.DRAFT);
        assertThat(actions(forgotten)).containsExactly("EVENT_CLOSE", "EVENT_COMPLETE");
        assertThat(actions(started)).containsExactly("EVENT_CLOSE");
        assertThat(actions(future)).isEmpty();
    }

    @Test
    void manualCloseAndCompleteWriteAuditRowsAttributedToTheOrganizer() {
        LocalDate today = LocalDate.now(BackendApplication.TIME_ZONE);
        UserAccount organizer = organizer();
        Event event = event(organizer, Event.Status.OPEN, today.minusDays(1), today);
        entityManager.flush();

        service.close(organizer.getId(), event.getId());
        service.complete(organizer.getId(), event.getId());
        entityManager.flush();

        assertThat(statusOf(event)).isEqualTo(Event.Status.COMPLETED);
        assertThat(jdbc.queryForList("SELECT DISTINCT actor_id FROM audit_log WHERE target_id = ?", String.class,
                event.getId().toString())).containsExactly(organizer.getId().toString());
    }

    @Test
    void completingReleasesAnUnreviewedBookingInTheRealDatabase() {
        LocalDate today = LocalDate.now(BackendApplication.TIME_ZONE);
        UserAccount organizer = organizer();
        Event ended = event(organizer, Event.Status.CLOSED, today.minusDays(3), today.minusDays(1));
        EventZone zone = new EventZone();
        zone.setEvent(ended);
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
        Booking booking = new Booking();
        booking.setEvent(ended);
        booking.setVendor(vendor());
        booking.setZone(zone);
        booking.setProductCategory("อาหาร");
        booking.setStatus(Booking.Status.PENDING_APPROVAL);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(booking);
        entityManager.flush();

        job.advance(today);
        entityManager.flush();
        entityManager.clear();

        assertThat(statusOf(ended)).isEqualTo(Event.Status.COMPLETED);
        Booking released = entityManager.find(Booking.class, booking.getId());
        assertThat(released.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(released.getReason()).isEqualTo(EventLifecycleService.LEFTOVER_REASON);
    }

    private UserAccount vendor() {
        UUID id = authService.register(new RegisterRequest(RegisterRequest.Role.VENDOR,
                UUID.randomUUID() + "@example.com", "password123", "ผู้ค้า", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }

    private Event.Status statusOf(Event event) {
        return entityManager.find(Event.class, event.getId()).getStatus();
    }

    private List<String> actions(Event event) {
        return jdbc.queryForList("SELECT action FROM audit_log WHERE target_id = ? ORDER BY id", String.class,
                event.getId().toString());
    }

    private Event event(UserAccount organizer, Event.Status status, LocalDate start, LocalDate end) {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานวงจรสถานะ");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(start);
        event.setEndDate(end);
        event.setStatus(status);
        entityManager.persist(event);
        return event;
    }

    private UserAccount organizer() {
        UUID id = authService.register(new RegisterRequest(RegisterRequest.Role.ORGANIZER,
                UUID.randomUUID() + "@example.com", "password123", "ผู้จัด", "0800000000", null)).account().id();
        UserAccount organizer = entityManager.find(UserAccount.class, id);
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        return organizer;
    }
}
