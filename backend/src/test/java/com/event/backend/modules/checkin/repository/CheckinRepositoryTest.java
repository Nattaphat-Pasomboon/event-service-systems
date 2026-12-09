package com.event.backend.modules.checkin.repository;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.checkin.service.CheckinToken;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-", "app.payment-expiry.cron=-", "app.no-show.cron=-"})
@Transactional
class CheckinRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);

    @Autowired
    EntityManager entityManager;
    @Autowired
    BookingRepository repository;

    @Test
    void checkinColumnsSurviveReload() {
        Event event = event();
        EventZone zone = zone(event, "A");
        Booking booking = booking(event, zone, "A01", Booking.Status.PAID);
        UserAccount organizer = event.getOrganizer();
        booking.setCheckinTokenHash(CheckinToken.hash("t"));
        booking.setCheckedInAt(NOW);
        booking.setAttendanceStatus(Booking.Attendance.ATTENDED);
        booking.setCheckedInBy(organizer);
        entityManager.flush();
        entityManager.clear();

        Booking found = repository.findById(booking.getId()).orElseThrow();

        assertThat(found.getCheckinTokenHash()).isEqualTo(CheckinToken.hash("t"));
        assertThat(found.getCheckedInAt()).isEqualTo(NOW);
        assertThat(found.getCheckedInBy().getId()).isEqualTo(organizer.getId());
    }

    @Test
    void tokenHashIsUnique() {
        Event event = event();
        EventZone zone = zone(event, "A");
        booking(event, zone, "A01", Booking.Status.PAID).setCheckinTokenHash("h".repeat(64));
        entityManager.flush();
        Booking other = booking(event, zone, "A02", Booking.Status.PAID);
        other.setCheckinTokenHash("h".repeat(64));

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("uk_booking_checkin_token");
    }

    @Test
    void checkInNeedsBothTimeAndWhoAndPaidStatus() {
        Event event = event();
        EventZone zone = zone(event, "A");
        Booking timeOnly = booking(event, zone, "A01", Booking.Status.PAID);
        timeOnly.setCheckedInAt(NOW);
        timeOnly.setAttendanceStatus(Booking.Attendance.ATTENDED);
        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_booking_checkin");
        entityManager.clear();

        Event second = event();
        EventZone secondZone = zone(second, "A");
        Booking unpaid = booking(second, secondZone, "A01", Booking.Status.AWAITING_PAYMENT);
        unpaid.setCheckedInAt(NOW);
        unpaid.setAttendanceStatus(Booking.Attendance.ATTENDED);
        unpaid.setCheckedInBy(second.getOrganizer());
        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_booking_checkin");
    }

    @Test
    void attendanceListsOnlyPaidBookingsOfTheEventOrderedByZoneThenBooth() {
        Event event = event();
        EventZone b = zone(event, "B");
        EventZone a = zone(event, "A");
        Booking b1 = booking(event, b, "B01", Booking.Status.PAID);
        Booking a2 = booking(event, a, "A02", Booking.Status.PAID);
        Booking a1 = booking(event, a, "A01", Booking.Status.PAID);
        booking(event, a, "A03", Booking.Status.AWAITING_PAYMENT);
        booking(event, a, "A04", Booking.Status.CANCELLED);
        Event other = event();
        booking(other, zone(other, "A"), "A01", Booking.Status.PAID);
        entityManager.flush();
        entityManager.clear();

        List<Booking> found = repository.findAttendance(event.getId(), Booking.Status.PAID);

        assertThat(found).extracting(Booking::getId).containsExactly(a1.getId(), a2.getId(), b1.getId());
        // กราฟที่ดึงไว้ทำให้อ่านต่อได้โดยไม่ต้องมี session
        assertThat(found.get(0).getVendor().getDisplayName()).isNotNull();
        assertThat(found.get(0).getZone().getName()).isEqualTo("A");
        assertThat(found.get(0).getBooth().getCode()).isEqualTo("A01");
    }

    @Test
    void tokenLookupIsScopedToTheEvent() {
        Event event = event();
        Booking booking = booking(event, zone(event, "A"), "A01", Booking.Status.PAID);
        booking.setCheckinTokenHash(CheckinToken.hash("secret"));
        entityManager.flush();

        assertThat(repository.findIdByCheckinTokenHash(CheckinToken.hash("secret"), event.getId()))
                .contains(booking.getId());
        assertThat(repository.findIdByCheckinTokenHash(CheckinToken.hash("secret"), UUID.randomUUID())).isEmpty();
        assertThat(repository.findIdByCheckinTokenHash(CheckinToken.hash("other"), event.getId())).isEmpty();
    }

    @Test
    void countsSplitPaidAndCheckedIn() {
        Event event = event();
        EventZone zone = zone(event, "A");
        Booking in = booking(event, zone, "A01", Booking.Status.PAID);
        in.setCheckedInAt(NOW);
        in.setAttendanceStatus(Booking.Attendance.ATTENDED);
        in.setCheckedInBy(event.getOrganizer());
        booking(event, zone, "A02", Booking.Status.PAID);
        booking(event, zone, "A03", Booking.Status.AWAITING_PAYMENT);
        entityManager.flush();

        assertThat(repository.countByEvent_IdAndStatus(event.getId(), Booking.Status.PAID)).isEqualTo(2);
        assertThat(repository.countByEvent_IdAndStatusAndCheckedInAtIsNotNull(event.getId(), Booking.Status.PAID))
                .isEqualTo(1);
        assertThat(repository.countByEvent_IdAndStatus(UUID.randomUUID(), Booking.Status.PAID)).isZero();
    }

    private Event event() {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setStatus(Event.Status.OPEN);
        event.setOrganizer(account(UserAccount.Role.ORGANIZER));
        entityManager.persist(event);
        return event;
    }

    private EventZone zone(Event event, String name) {
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName(name);
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
        return zone;
    }

    private Booking booking(Event event, EventZone zone, String boothCode, Booking.Status status) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(boothCode);
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        entityManager.persist(booth);
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setVendor(account(UserAccount.Role.VENDOR));
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(NOW.minusDays(5));
        booking.setDecidedAt(NOW.minusDays(4));
        entityManager.persist(booking);
        return booking;
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("checkin test");
        account.setCreatedAt(NOW);
        entityManager.persist(account);
        return account;
    }
}
