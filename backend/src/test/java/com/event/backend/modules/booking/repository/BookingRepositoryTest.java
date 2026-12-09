package com.event.backend.modules.booking.repository;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.entity.BookingPreferredBooth;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@Transactional
class BookingRepositoryTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 1, 8, 0);

    @Autowired
    EntityManager entityManager;
    @Autowired
    BookingRepository repository;
    @Autowired
    VendorProfileRepository vendorRepository;
    @Autowired
    BookingPreferredBoothRepository preferredRepository;

    @Test
    void listStaysInsideEventAndCanFilterByStatus() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking newer = booking(zone, Booking.Status.PENDING_APPROVAL, 2);
        Booking older = booking(zone, Booking.Status.REJECTED, 1);
        booking(zone(Event.Status.OPEN), Booking.Status.PENDING_APPROVAL, 1);
        entityManager.flush();
        UUID eventId = zone.getEvent().getId();
        PageRequest page = PageRequest.of(0, 10, Sort.by("submittedAt", "id"));

        assertThat(repository.findByEvent_Id(eventId, page).getContent()).containsExactly(older, newer);
        assertThat(repository.findByEvent_IdAndStatus(eventId, Booking.Status.PENDING_APPROVAL, page).getContent())
                .containsExactly(newer);
        assertThat(repository.findByIdForUpdate(newer.getId())).contains(newer);
    }

    @Test
    void jobSeesOnlyOldPendingBookingOfOpenedEvent() {
        Booking open = booking(zone(Event.Status.OPEN), Booking.Status.PENDING_APPROVAL, 1);
        Booking closed = booking(zone(Event.Status.CLOSED), Booking.Status.PENDING_APPROVAL, 2);
        Booking tooNew = booking(zone(Event.Status.OPEN), Booking.Status.PENDING_APPROVAL, 9);
        Booking decided = booking(zone(Event.Status.OPEN), Booking.Status.AWAITING_PAYMENT, 1);
        Booking cancelledEvent = booking(zone(Event.Status.CANCELLED), Booking.Status.PENDING_APPROVAL, 1);
        entityManager.flush();

        assertThat(repository.findIdByStatus(Booking.Status.PENDING_APPROVAL, BASE.plusDays(5),
                List.of(Event.Status.OPEN, Event.Status.CLOSED)))
                .containsSubsequence(open.getId(), closed.getId())
                .doesNotContain(tooNew.getId(), decided.getId(), cancelledEvent.getId());
    }

    @Test
    void shopIsFoundByVendorAccount() {
        UserAccount vendor = account(UserAccount.Role.VENDOR);
        VendorProfile profile = new VendorProfile();
        profile.setUser(vendor);
        profile.setShopName("ร้านทดสอบ");
        entityManager.persist(profile);
        entityManager.flush();

        assertThat(vendorRepository.findByUser_IdIn(List.of(vendor.getId()))).containsExactly(profile);
        assertThat(vendorRepository.findByUser_IdIn(List.of())).isEmpty();
    }

    @Test
    void boothHoldsOneOpenBooking() {
        EventBooth booth = booth(zone(Event.Status.OPEN), "A01");
        booking(booth.getZone(), Booking.Status.AWAITING_PAYMENT, 1).setBooth(booth);
        Booking second = booking(booth.getZone(), Booking.Status.PENDING_APPROVAL, 2);
        second.setBooth(booth);

        assertThatThrownBy(() -> repository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_booking_open_booth");
    }

    @Test
    void vendorHoldsOneOpenBookingPerEvent() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking first = booking(zone, Booking.Status.PENDING_APPROVAL, 1);
        entityManager.flush();
        Booking second = unsaved(zone, Booking.Status.AWAITING_PAYMENT, 2);
        second.setVendor(first.getVendor());

        assertThatThrownBy(() -> repository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_booking_open_vendor");
    }

    @Test
    void closedBookingFreesBoothAndVendor() {
        EventBooth booth = booth(zone(Event.Status.OPEN), "A01");
        Booking rejected = booking(booth.getZone(), Booking.Status.REJECTED, 1);
        rejected.setBooth(booth);
        Booking cancelled = booking(booth.getZone(), Booking.Status.CANCELLED, 2);
        cancelled.setBooth(booth);
        cancelled.setVendor(rejected.getVendor());
        Booking again = booking(booth.getZone(), Booking.Status.PENDING_APPROVAL, 3);
        again.setBooth(booth);
        again.setVendor(rejected.getVendor());

        entityManager.flush();

        assertThat(repository.findByIdForUpdate(again.getId())).contains(again);
    }

    @Test
    void boothMustBelongToZoneOfBooking() {
        EventZone zone = zone(Event.Status.OPEN);
        EventZone other = new EventZone();
        other.setEvent(zone.getEvent());
        other.setName("B");
        other.setPrice(BigDecimal.ONE);
        entityManager.persist(other);
        EventBooth boothOfOther = booth(other, "B01");
        Booking booking = unsaved(zone, Booking.Status.PENDING_APPROVAL, 1);
        booking.setBooth(boothOfOther);

        assertThatThrownBy(() -> repository.saveAndFlush(booking))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_booking_booth_zone");
    }

    @Test
    void preferredBoothKeepsPriorityOrder() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking booking = booking(zone, Booking.Status.AWAITING_PAYMENT, 1);
        EventBooth third = booth(zone, "A03");
        EventBooth first = booth(zone, "A01");
        EventBooth second = booth(zone, "A02");
        preferred(booking, third, 3);
        preferred(booking, first, 1);
        preferred(booking, second, 2);
        entityManager.flush();
        entityManager.clear();

        assertThat(preferredRepository.findByBooking_IdInOrderByPriority(List.of(booking.getId())))
                .extracting(item -> item.getBooth().getCode(), BookingPreferredBooth::getPriority)
                .containsExactly(tuple("A01", 1), tuple("A02", 2), tuple("A03", 3));
    }

    @Test
    void preferredBoothAllowsThreeAtMost() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking booking = booking(zone, Booking.Status.AWAITING_PAYMENT, 1);
        BookingPreferredBooth fourth = preferred(booking, booth(zone, "A04"), 4);

        assertThatThrownBy(() -> preferredRepository.saveAndFlush(fourth))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_booking_preferred_booth_priority");
    }

    @Test
    void preferredBoothPriorityAndBoothAreUniquePerBooking() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking booking = booking(zone, Booking.Status.AWAITING_PAYMENT, 1);
        EventBooth booth = booth(zone, "A01");
        preferred(booking, booth, 1);
        entityManager.flush();
        BookingPreferredBooth samePriority = preferred(booking, booth(zone, "A02"), 1);

        assertThatThrownBy(() -> preferredRepository.saveAndFlush(samePriority))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_booking_preferred_booth_priority");
    }

    @Test
    void preferredBoothCannotRepeatBooth() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking booking = booking(zone, Booking.Status.AWAITING_PAYMENT, 1);
        EventBooth booth = booth(zone, "A01");
        preferred(booking, booth, 1);
        entityManager.flush();
        BookingPreferredBooth repeated = preferred(booking, booth, 2);

        assertThatThrownBy(() -> preferredRepository.saveAndFlush(repeated))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_booking_preferred_booth_booth");
    }

    @Test
    void preferredBoothMustBeInZoneOfBooking() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking booking = booking(zone, Booking.Status.AWAITING_PAYMENT, 1);
        EventZone other = new EventZone();
        other.setEvent(zone.getEvent());
        other.setName("B");
        other.setPrice(BigDecimal.ONE);
        entityManager.persist(other);
        BookingPreferredBooth wrongZone = preferredOf(booking, booth(other, "B01"), 1);

        assertThatThrownBy(() -> preferredRepository.saveAndFlush(wrongZone))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_booking_preferred_booth_booth");
    }

    @Test
    void preferredBoothMustMatchZoneOfBookingRow() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking booking = booking(zone, Booking.Status.AWAITING_PAYMENT, 1);
        EventZone other = new EventZone();
        other.setEvent(zone.getEvent());
        other.setName("B");
        other.setPrice(BigDecimal.ONE);
        entityManager.persist(other);
        BookingPreferredBooth otherZone = preferredOf(booking, booth(other, "B01"), 1);
        otherZone.setZoneId(other.getId());

        assertThatThrownBy(() -> preferredRepository.saveAndFlush(otherZone))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_booking_preferred_booth_booking");
    }

    @Test
    void heldBoothComesFromOpenBookingOnly() {
        EventZone zone = zone(Event.Status.OPEN);
        EventBooth taken = booth(zone, "A01");
        EventBooth released = booth(zone, "A02");
        EventBooth untouched = booth(zone, "A03");
        booking(zone, Booking.Status.AWAITING_PAYMENT, 1).setBooth(taken);
        booking(zone, Booking.Status.REJECTED, 2).setBooth(released);
        entityManager.flush();

        assertThat(repository.findBoothIdHeld(
                List.of(taken.getId(), released.getId(), untouched.getId()), Booking.OPEN_STATUS))
                .containsExactly(taken.getId());
        assertThat(repository.existsByBooth_IdAndStatusIn(taken.getId(), Booking.OPEN_STATUS)).isTrue();
        assertThat(repository.existsByBooth_IdAndStatusIn(released.getId(), Booking.OPEN_STATUS)).isFalse();
        assertThat(repository.existsByBooth_IdAndStatusIn(untouched.getId(), Booking.OPEN_STATUS)).isFalse();
    }

    @Test
    void unallocatedIsApprovedBookingWithoutBooth() {
        EventZone zone = zone(Event.Status.OPEN);
        Booking waiting = booking(zone, Booking.Status.AWAITING_PAYMENT, 1);
        Booking allocated = booking(zone, Booking.Status.AWAITING_PAYMENT, 2);
        allocated.setBooth(booth(zone, "A01"));
        booking(zone, Booking.Status.PENDING_APPROVAL, 3);
        entityManager.flush();

        assertThat(repository.findByEvent_IdAndStatusAndBoothIsNull(zone.getEvent().getId(),
                Booking.Status.AWAITING_PAYMENT, PageRequest.of(0, 10)).getContent()).containsExactly(waiting);
    }

    private BookingPreferredBooth preferred(Booking booking, EventBooth booth, int priority) {
        BookingPreferredBooth preferred = preferredOf(booking, booth, priority);
        entityManager.persist(preferred);
        return preferred;
    }

    /** event และ zone ตามการจอง ผู้เรียกแก้ได้ก่อนบันทึก */
    private BookingPreferredBooth preferredOf(Booking booking, EventBooth booth, int priority) {
        BookingPreferredBooth preferred = new BookingPreferredBooth();
        preferred.setBooking(booking);
        preferred.setEventId(booking.getEvent().getId());
        preferred.setZoneId(booking.getZone().getId());
        preferred.setBooth(booth);
        preferred.setPriority(priority);
        return preferred;
    }

    private EventBooth booth(EventZone zone, String code) {
        EventBooth booth = new EventBooth();
        booth.setEvent(zone.getEvent());
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        entityManager.persist(booth);
        return booth;
    }

    private EventZone zone(Event.Status status) {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setStatus(status);
        entityManager.persist(event);
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName("A");
        zone.setPrice(BigDecimal.TEN);
        entityManager.persist(zone);
        return zone;
    }

    private Booking booking(EventZone zone, Booking.Status status, int day) {
        Booking booking = unsaved(zone, status, day);
        entityManager.persist(booking);
        return booking;
    }

    private Booking unsaved(EventZone zone, Booking.Status status, int day) {
        Booking booking = new Booking();
        booking.setEvent(zone.getEvent());
        booking.setZone(zone);
        booking.setVendor(account(UserAccount.Role.VENDOR));
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(BASE.plusDays(day));
        return booking;
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("repository test");
        account.setCreatedAt(BASE);
        entityManager.persist(account);
        return account;
    }
}
