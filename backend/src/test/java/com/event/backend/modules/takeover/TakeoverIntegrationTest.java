package com.event.backend.modules.takeover;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.takeover.dto.TakeoverView;
import com.event.backend.modules.takeover.service.TakeoverService;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class TakeoverIntegrationTest {

    @Autowired
    TakeoverService service;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anAdminTakesOverAndActsForASuspendedOrganizerWithTheAdminAsTheRecordedActor() {
        UserAccount admin = admin();
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        Event event = event(organizer, Event.Status.OPEN);
        Booking booking = booking(event, account(RegisterRequest.Role.VENDOR));
        organizer.setStatus(UserAccount.Status.SUSPENDED);
        entityManager.flush();
        actAs(admin, "ROLE_ADMIN");

        TakeoverView started = service.start(admin.getId(), event.getId());
        TakeoverView again = service.start(admin.getId(), event.getId());

        assertThat(started.organizerId()).isEqualTo(organizer.getId());
        assertThat(again.startedAt()).isEqualTo(started.startedAt());
        assertThat(service.actorForBooking(admin.getId(), booking.getId(), "BOOKING_DECIDE"))
                .isEqualTo(organizer.getId());
        assertThat(service.actorForEvent(admin.getId(), event.getId(), "EVENT_CANCEL")).isEqualTo(organizer.getId());

        List<AuditLog> logs = entityManager.createQuery("select a from AuditLog a where a.targetId = :id "
                        + "order by a.id", AuditLog.class).setParameter("id", event.getId()).getResultList();
        assertThat(logs).extracting(AuditLog::getAction)
                .containsExactly("TAKEOVER_START", "TAKEOVER_ACT", "TAKEOVER_ACT");
        assertThat(logs).allSatisfy(log -> assertThat(log.getActor().getId()).isEqualTo(admin.getId()));
        assertThat(logs.get(1).getDetail()).contains("BOOKING_DECIDE").contains(organizer.getEmail());
    }

    @Test
    void takeoverIsRefusedWhileTheOrganizerIsActiveOrTheEventIsNotRunning() {
        UserAccount admin = admin();
        UserAccount active = account(RegisterRequest.Role.ORGANIZER);
        UserAccount suspended = account(RegisterRequest.Role.ORGANIZER);
        suspended.setStatus(UserAccount.Status.SUSPENDED);
        Event running = event(active, Event.Status.OPEN);
        Event draft = event(suspended, Event.Status.DRAFT);
        entityManager.flush();
        actAs(admin, "ROLE_ADMIN");

        assertThatThrownBy(() -> service.start(admin.getId(), running.getId()))
                .isInstanceOf(BusinessException.class).hasMessage("ผู้จัดงานยังใช้งานได้ ดูแลงานแทนไม่ได้");
        assertThatThrownBy(() -> service.start(admin.getId(), draft.getId()))
                .isInstanceOf(BusinessException.class).hasMessage("ดูแลแทนได้เฉพาะงานที่เปิดจองหรือปิดจองแล้ว");
        assertThatThrownBy(() -> service.start(admin.getId(), UUID.randomUUID()))
                .isInstanceOf(BusinessException.class).hasMessage("ไม่พบ Event");
    }

    @Test
    void anAdminWithoutAnOpenTakeoverOrAfterTheOrganizerIsReactivatedCannotAct() {
        UserAccount admin = admin();
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        organizer.setStatus(UserAccount.Status.SUSPENDED);
        Event event = event(organizer, Event.Status.OPEN);
        entityManager.flush();
        actAs(admin, "ROLE_ADMIN");

        assertThatThrownBy(() -> service.actorForEvent(admin.getId(), event.getId(), "CHECKIN"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ต้องเริ่มดูแลงานนี้แทนก่อน");

        service.start(admin.getId(), event.getId());
        organizer.setStatus(UserAccount.Status.ACTIVE);
        entityManager.flush();
        assertThatThrownBy(() -> service.actorForEvent(admin.getId(), event.getId(), "CHECKIN"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ต้องเริ่มดูแลงานนี้แทนก่อน");

        organizer.setStatus(UserAccount.Status.SUSPENDED);
        entityManager.flush();
        assertThat(service.actorForEvent(admin.getId(), event.getId(), "CHECKIN")).isEqualTo(organizer.getId());
        service.end(admin.getId(), event.getId());
        assertThatThrownBy(() -> service.actorForEvent(admin.getId(), event.getId(), "CHECKIN"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.end(admin.getId(), event.getId()))
                .isInstanceOf(BusinessException.class).hasMessage("ไม่ได้ดูแลงานนี้แทนอยู่");
    }

    @Test
    void anotherAdminsTakeoverDoesNotCountForMe() {
        UserAccount owner = admin();
        UserAccount other = admin();
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        organizer.setStatus(UserAccount.Status.SUSPENDED);
        Event event = event(organizer, Event.Status.OPEN);
        entityManager.flush();
        actAs(owner, "ROLE_ADMIN");
        service.start(owner.getId(), event.getId());
        actAs(other, "ROLE_ADMIN");

        assertThatThrownBy(() -> service.actorForEvent(other.getId(), event.getId(), "CHECKIN"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ต้องเริ่มดูแลงานนี้แทนก่อน");
    }

    @Test
    void anOrganizerKeepsActingAsThemselvesWithoutAnyLookup() {
        UUID organizerId = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                organizerId, null, List.of(new SimpleGrantedAuthority("ROLE_ORGANIZER"))));

        assertThat(service.actorForEvent(organizerId, UUID.randomUUID(), "CHECKIN")).isEqualTo(organizerId);
        assertThat(service.actorForBooking(organizerId, UUID.randomUUID(), "BOOKING_DECIDE")).isEqualTo(organizerId);
        assertThat(service.requireOrganizerScope(organizerId)).isEqualTo(organizerId);
    }

    @Test
    void anAdminMustNameTheEventWhenListingOrganizerData() {
        UserAccount admin = admin();
        actAs(admin, "ROLE_ADMIN");

        assertThatThrownBy(() -> service.requireOrganizerScope(admin.getId()))
                .isInstanceOf(BusinessException.class).hasMessage("Admin ต้องระบุ eventId ของงานที่ดูแลแทน");
    }

    private void actAs(UserAccount user, String authority) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                user.getId(), null, List.of(new SimpleGrantedAuthority(authority))));
    }

    private UserAccount admin() {
        UserAccount admin = account(RegisterRequest.Role.VENDOR);
        admin.setRole(UserAccount.Role.ADMIN);
        entityManager.flush();
        return admin;
    }

    private Event event(UserAccount organizer, Event.Status status) {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานทดสอบ");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
        event.setEndDate(event.getStartDate());
        event.setStatus(status);
        entityManager.persist(event);
        return event;
    }

    private Booking booking(Event event, UserAccount vendor) {
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setVendor(vendor);
        booking.setProductCategory("อาหาร");
        booking.setStatus(Booking.Status.PENDING_APPROVAL);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(booking);
        return booking;
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
