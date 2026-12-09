package com.event.backend.modules.penalty.repository;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.penalty.entity.BookingAppeal;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-"})
@Transactional
class PenaltyRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 12, 0);
    private static final LocalDateTime EPOCH = LocalDateTime.of(1970, 1, 1, 0, 0);

    @Autowired
    EntityManager entityManager;
    @Autowired
    BookingRepository bookingRepository;
    @Autowired
    VendorPenaltyRepository penaltyRepository;
    @Autowired
    BookingAppealRepository appealRepository;

    // ---------- booking attendance ----------

    @Test
    void attendanceColumnsSurviveReload() {
        Booking booking = noShowBooking(event(LocalDate.of(2026, 12, 14), LocalTime.of(9, 0)), account(), NOW);
        entityManager.flush();
        entityManager.clear();

        Booking found = bookingRepository.findById(booking.getId()).orElseThrow();

        assertThat(found.getAttendanceStatus()).isEqualTo(Booking.Attendance.NO_SHOW);
        assertThat(found.getNoShowAt()).isEqualTo(NOW);
    }

    @Test
    void noShowStampAndStatusMustGoTogether() {
        Booking booking = booking(event(LocalDate.of(2026, 12, 14), null), account(), Booking.Status.PAID);
        booking.setAttendanceStatus(Booking.Attendance.NO_SHOW);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_booking_no_show");
        entityManager.clear();

        Booking stamp = booking(event(LocalDate.of(2026, 12, 14), null), account(), Booking.Status.PAID);
        stamp.setNoShowAt(NOW);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_booking_no_show");
    }

    @Test
    void attendedStatusAndCheckInMustGoTogether() {
        Booking booking = booking(event(LocalDate.of(2026, 12, 14), null), account(), Booking.Status.PAID);
        booking.setAttendanceStatus(Booking.Attendance.ATTENDED);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_booking_attended");
    }

    @Test
    void openTimeSurvivesReload() {
        Event event = event(LocalDate.of(2026, 12, 14), LocalTime.of(9, 30));
        entityManager.flush();
        entityManager.clear();

        assertThat(entityManager.find(Event.class, event.getId()).getOpenTime()).isEqualTo(LocalTime.of(9, 30));
    }

    // ---------- countNoShow ----------

    @Test
    void countsOnlyThisVendorsNoShowAcrossOrganizers() {
        UserAccount vendor = account();
        noShowBooking(event(LocalDate.of(2026, 12, 1), null), vendor, NOW.minusDays(10));
        noShowBooking(event(LocalDate.of(2026, 12, 2), null), vendor, NOW.minusDays(5));
        noShowBooking(event(LocalDate.of(2026, 12, 3), null), account(), NOW.minusDays(5));
        Booking excused = booking(event(LocalDate.of(2026, 12, 4), null), vendor, Booking.Status.PAID);
        excused.setAttendanceStatus(Booking.Attendance.EXCUSED);
        entityManager.flush();

        assertThat(bookingRepository.countNoShow(vendor.getId(), Booking.Attendance.NO_SHOW, EPOCH)).isEqualTo(2);
        assertThat(bookingRepository.countNoShow(UUID.randomUUID(), Booking.Attendance.NO_SHOW, EPOCH)).isZero();
    }

    @Test
    void countStartsFromTheResetPointInclusive() {
        UserAccount vendor = account();
        noShowBooking(event(LocalDate.of(2026, 12, 1), null), vendor, NOW.minusDays(10));
        noShowBooking(event(LocalDate.of(2026, 12, 2), null), vendor, NOW.minusDays(5));
        entityManager.flush();

        assertThat(bookingRepository.countNoShow(vendor.getId(), Booking.Attendance.NO_SHOW, NOW.minusDays(5)))
                .isEqualTo(1);
        assertThat(bookingRepository.countNoShow(vendor.getId(), Booking.Attendance.NO_SHOW,
                NOW.minusDays(5).plusSeconds(1))).isZero();
    }

    // ---------- candidates ----------

    @Test
    void candidatesArePaidUndecidedBookingsOfStartedEventsWithOpenTime() {
        LocalDate today = NOW.toLocalDate();
        Booking due = booking(event(today, LocalTime.of(9, 0)), account(), Booking.Status.PAID);
        Booking started = booking(event(today.minusDays(2), LocalTime.of(9, 0)), account(), Booking.Status.PAID);
        booking(event(today.plusDays(1), LocalTime.of(9, 0)), account(), Booking.Status.PAID);
        booking(event(today, null), account(), Booking.Status.PAID);
        booking(event(today, LocalTime.of(9, 0)), account(), Booking.Status.AWAITING_PAYMENT);
        Booking decided = booking(event(today, LocalTime.of(9, 0)), account(), Booking.Status.PAID);
        decided.setAttendanceStatus(Booking.Attendance.EXCUSED);
        Event cancelled = event(today, LocalTime.of(9, 0));
        cancelled.setStatus(Event.Status.CANCELLED);
        booking(cancelled, account(), Booking.Status.PAID);
        entityManager.flush();

        List<UUID> found = bookingRepository.findIdNoShowCandidate(Booking.Status.PAID,
                List.of(Event.Status.OPEN, Event.Status.CLOSED), today);

        assertThat(found).containsExactly(started.getId(), due.getId());
    }

    // ---------- vendor_penalty ----------

    @Test
    void penaltyRowRoundTripsAndBanQueryFindsOnlyExpired() {
        UserAccount expired = account();
        UserAccount running = account();
        UserAccount active = account();
        penalty(expired, VendorPenalty.Status.BANNED, 3, NOW.minusMinutes(1));
        penalty(running, VendorPenalty.Status.BANNED, 3, NOW.plusDays(30));
        penalty(active, VendorPenalty.Status.ACTIVE, 1, null);
        entityManager.flush();
        entityManager.clear();

        List<VendorPenalty> found = penaltyRepository.findByStatusAndBannedUntilLessThanEqual(
                VendorPenalty.Status.BANNED, NOW);

        assertThat(found).extracting(VendorPenalty::getVendorId).containsExactly(expired.getId());
        assertThat(penaltyRepository.findById(active.getId()).orElseThrow().getNoShowCount()).isEqualTo(1);
    }

    @Test
    void bannedNeedsEndDateAndNegativeCountIsRejected() {
        penalty(account(), VendorPenalty.Status.BANNED, 3, null);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_vendor_penalty");
        entityManager.clear();

        penalty(account(), VendorPenalty.Status.ACTIVE, -1, null);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_vendor_penalty");
    }

    // ---------- booking_appeal ----------

    @Test
    void vendorCanHaveOnlyOnePendingAppealButManyDecided() {
        UserAccount vendor = account();
        UserAccount admin = account();
        BookingAppeal old = appeal(vendor, BookingAppeal.Status.REJECTED, admin);
        appeal(vendor, BookingAppeal.Status.ACCEPTED, admin);
        appeal(vendor, BookingAppeal.Status.PENDING, null);
        appeal(account(), BookingAppeal.Status.PENDING, null);
        entityManager.flush();

        assertThat(appealRepository.existsByVendor_IdAndStatus(vendor.getId(), BookingAppeal.Status.PENDING)).isTrue();
        assertThat(appealRepository.findFirstByVendor_IdOrderByCreatedAtDesc(vendor.getId())).isPresent();
        assertThat(old.getId()).isNotNull();

        appeal(vendor, BookingAppeal.Status.PENDING, null);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("uk_booking_appeal_pending");
    }

    @Test
    void decidedAppealMustCarryDecisionAndPendingMustNot() {
        UserAccount admin = account();
        BookingAppeal decidedWithoutNote = appeal(account(), BookingAppeal.Status.REJECTED, admin);
        decidedWithoutNote.setDecisionNote(null);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_booking_appeal");
        entityManager.clear();

        BookingAppeal pendingWithDecision = appeal(account(), BookingAppeal.Status.PENDING, null);
        pendingWithDecision.setDecidedAt(NOW);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(Exception.class)
                .hasMessageContaining("chk_booking_appeal");
    }

    @Test
    void listByStatusIsNewestFirstWithVendorLoaded() {
        UserAccount first = account();
        UserAccount second = account();
        appeal(first, BookingAppeal.Status.PENDING, null).setCreatedAt(NOW.minusDays(2));
        appeal(second, BookingAppeal.Status.PENDING, null).setCreatedAt(NOW.minusDays(1));
        entityManager.flush();
        entityManager.clear();

        var page = appealRepository.findByStatus(BookingAppeal.Status.PENDING,
                org.springframework.data.domain.PageRequest.of(0, 10,
                        org.springframework.data.domain.Sort.by("createdAt")));

        assertThat(page.getContent()).extracting(a -> a.getVendor().getId())
                .containsSubsequence(first.getId(), second.getId());
    }

    // ---------- helpers ----------

    private Event event(LocalDate start, LocalTime openTime) {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setStatus(Event.Status.OPEN);
        event.setOrganizer(account());
        event.setStartDate(start);
        event.setEndDate(start.plusDays(1));
        event.setOpenTime(openTime);
        entityManager.persist(event);
        return event;
    }

    private Booking noShowBooking(Event event, UserAccount vendor, LocalDateTime at) {
        Booking booking = booking(event, vendor, Booking.Status.PAID);
        booking.setAttendanceStatus(Booking.Attendance.NO_SHOW);
        booking.setNoShowAt(at);
        return booking;
    }

    private Booking booking(Event event, UserAccount vendor, Booking.Status status) {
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
        booking.setStatus(status);
        booking.setSubmittedAt(NOW.minusDays(5));
        booking.setDecidedAt(NOW.minusDays(4));
        entityManager.persist(booking);
        return booking;
    }

    private VendorPenalty penalty(UserAccount vendor, VendorPenalty.Status status, int count,
                                  LocalDateTime bannedUntil) {
        VendorPenalty row = new VendorPenalty(vendor.getId(), NOW);
        row.setStatus(status);
        row.setNoShowCount(count);
        row.setBannedUntil(bannedUntil);
        entityManager.persist(row);
        return row;
    }

    private BookingAppeal appeal(UserAccount vendor, BookingAppeal.Status status, UserAccount admin) {
        BookingAppeal appeal = new BookingAppeal();
        appeal.setVendor(vendor);
        appeal.setMessage("ขอสิทธิ์คืน");
        appeal.setStatus(status);
        appeal.setCreatedAt(NOW);
        if (status != BookingAppeal.Status.PENDING) {
            appeal.setDecidedBy(admin);
            appeal.setDecidedAt(NOW);
            appeal.setDecisionNote("พิจารณาแล้ว");
        }
        entityManager.persist(appeal);
        return appeal;
    }

    private UserAccount account() {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(UserAccount.Role.VENDOR);
        account.setPasswordHash("unused");
        account.setDisplayName("penalty test");
        account.setCreatedAt(NOW);
        entityManager.persist(account);
        return account;
    }
}
