package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.dto.BookingRequest;
import com.event.backend.modules.booking.dto.BookingSubmit;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.dto.BoothHoldView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BoothHoldRepository;
import com.event.backend.modules.event.dto.FloorPlan;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.service.EventDiscoveryService;
import com.event.backend.modules.event.service.FloorPlanService;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
class BoothBookingIntegrationTest {

    private static final BookingSubmit FOOD = new BookingSubmit(" อาหาร ", "  ");

    @Autowired
    BoothBookingService service;
    @Autowired
    FloorPlanService floorPlanService;
    @Autowired
    EventDiscoveryService discoveryService;
    @Autowired
    BoothHoldRepository holdRepository;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    private Event event;
    private EventBooth first;
    private EventBooth second;
    private UserAccount vendor;
    private UserAccount other;

    @BeforeEach
    void publishedModeAEvent() {
        event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานจองบูธ");
        event.setOrganizer(account(RegisterRequest.Role.ORGANIZER));
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
        event.setEndDate(event.getStartDate().plusDays(1));
        event.setStatus(Event.Status.OPEN);
        event.setLayoutPublishedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(event);
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
        first = booth(zone, "A1");
        second = booth(zone, "A2");
        vendor = account(RegisterRequest.Role.VENDOR);
        other = account(RegisterRequest.Role.VENDOR);
    }

    @Test
    void holdLocksTheBoothForFifteenMinutesThenSubmitCreatesTheBooking() {
        LocalDateTime before = LocalDateTime.now(BackendApplication.TIME_ZONE);
        BoothHoldView held = service.hold(vendor.getId(), event.getId(), first.getId());

        assertThat(held.boothCode()).isEqualTo("A1");
        assertThat(held.price()).isEqualByComparingTo("1500");
        assertThat(held.expiresAt()).isBetween(before.plusMinutes(15), before.plusMinutes(16));
        assertThatThrownBy(() -> service.hold(other.getId(), event.getId(), first.getId()))
                .hasMessageContaining("กำลังทำรายการ");
        assertThat(state("A1")).isEqualTo(FloorPlan.BoothState.RESERVED);
        assertThat(available()).isEqualTo(1);
        // กดบูธเดิมซ้ำไม่ต่อเวลา
        assertThat(service.hold(vendor.getId(), event.getId(), first.getId()).expiresAt())
                .isEqualTo(held.expiresAt());
        // คนอื่นส่งคำขอด้วยการล็อกของเราไม่ได้
        assertThatThrownBy(() -> service.submit(other.getId(), held.id(), FOOD))
                .hasMessageContaining("ไม่พบการล็อกบูธ");

        BookingView booking = service.submit(vendor.getId(), held.id(), FOOD);
        entityManager.flush();

        assertThat(booking.status()).isEqualTo(Booking.Status.PENDING_APPROVAL);
        assertThat(booking.boothCode()).isEqualTo("A1");
        assertThat(booking.productCategory()).isEqualTo("อาหาร");
        assertThat(booking.productDetail()).isNull();
        assertThat(holdRepository.findById(held.id())).isEmpty();
        assertThat(state("A1")).isEqualTo(FloorPlan.BoothState.RESERVED);
        assertThatThrownBy(() -> service.hold(vendor.getId(), event.getId(), second.getId()))
                .hasMessageContaining("1 บูธต่อ 1 งาน");
        assertThatThrownBy(() -> service.hold(other.getId(), event.getId(), first.getId()))
                .hasMessageContaining("ถูกจองแล้ว");
    }

    @Test
    void anotherBoothNeedsTheCurrentHoldCancelledFirst() {
        UUID old = service.hold(vendor.getId(), event.getId(), first.getId()).id();

        assertThat(service.current(vendor.getId(), event.getId()).id()).isEqualTo(old);
        assertThat(service.current(other.getId(), event.getId())).isNull();
        assertThatThrownBy(() -> service.hold(vendor.getId(), event.getId(), second.getId()))
                .hasMessageContaining("ล็อกบูธ A1 อยู่");
        assertThatThrownBy(() -> service.release(other.getId(), old)).hasMessageContaining("ไม่พบการล็อกบูธ");
        assertThat(state("A1")).isEqualTo(FloorPlan.BoothState.RESERVED);

        service.release(vendor.getId(), old);
        entityManager.flush();

        assertThat(state("A1")).isEqualTo(FloorPlan.BoothState.AVAILABLE);
        assertThat(service.hold(vendor.getId(), event.getId(), second.getId()).boothCode()).isEqualTo("A2");
        assertThat(service.hold(other.getId(), event.getId(), first.getId()).boothCode()).isEqualTo("A1");
        assertThatThrownBy(() -> service.submit(vendor.getId(), old, FOOD))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void expiredHoldFreesTheBooth() {
        UUID holdId = service.hold(vendor.getId(), event.getId(), first.getId()).id();
        holdRepository.findById(holdId).orElseThrow()
                .setExpiresAt(LocalDateTime.now(BackendApplication.TIME_ZONE).minusSeconds(1));
        entityManager.flush();

        assertThat(service.current(vendor.getId(), event.getId())).isNull();
        assertThat(state("A1")).isEqualTo(FloorPlan.BoothState.AVAILABLE);
        assertThat(available()).isEqualTo(2);
        assertThatThrownBy(() -> service.submit(vendor.getId(), holdId, FOOD)).hasMessageContaining("หมดเวลา");
        assertThat(service.hold(other.getId(), event.getId(), first.getId()).boothCode()).isEqualTo("A1");
        // แถวที่หมดเวลาของเราถูกแทนไปแล้ว ล็อกบูธอื่นต่อได้
        assertThat(service.hold(vendor.getId(), event.getId(), second.getId()).boothCode()).isEqualTo("A2");
    }

    @Test
    void suspendedOrPenalisedVendorCannotBook() {
        UUID holdId = service.hold(vendor.getId(), event.getId(), first.getId()).id();
        vendor.setStatus(UserAccount.Status.SUSPENDED);
        assertThatThrownBy(() -> service.submit(vendor.getId(), holdId, FOOD)).hasMessageContaining("ระงับ");
        assertThatThrownBy(() -> service.hold(vendor.getId(), event.getId(), first.getId()))
                .hasMessageContaining("ระงับ");

        VendorPenalty penalty = new VendorPenalty();
        penalty.setVendorId(other.getId());
        penalty.setNoShowCount(3);
        penalty.setStatus(VendorPenalty.Status.BANNED);
        penalty.setBannedUntil(LocalDateTime.now(BackendApplication.TIME_ZONE).plusMonths(1));
        entityManager.persist(penalty);
        assertThatThrownBy(() -> service.hold(other.getId(), event.getId(), second.getId()))
                .hasMessageContaining("ห้ามจอง");
    }

    @Test
    void refusesWhenTheEventIsNotReadyForBoothSelection() {
        event.setLayoutPublishedAt(null);
        assertThatThrownBy(() -> service.hold(vendor.getId(), event.getId(), first.getId()))
                .hasMessageContaining("ยังไม่เผยแพร่ผัง");
        assertThatThrownBy(() -> floorPlanService.view(event.getId(), false)).isInstanceOf(BusinessException.class);

        event.setLayoutPublishedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        event.setBookingMode(Event.BookingMode.MODE_B);
        assertThatThrownBy(() -> service.hold(vendor.getId(), event.getId(), first.getId()))
                .hasMessageContaining("เลือกโซน");

        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStatus(Event.Status.CANCELLED);
        assertThatThrownBy(() -> service.hold(vendor.getId(), event.getId(), first.getId()))
                .hasMessageContaining("ไม่พบ Event");

        event.setStatus(Event.Status.OPEN);
        first.setStatus(EventBooth.Status.DISABLED);
        assertThatThrownBy(() -> service.hold(vendor.getId(), event.getId(), first.getId()))
                .hasMessageContaining("ไม่เปิดให้จอง");
        assertThat(state("A1")).isEqualTo(FloorPlan.BoothState.UNAVAILABLE);
    }

    @Test
    void zoneBookingTakesQuotaAndKeepsPreferencesWithoutLockingBooths() {
        event.setBookingMode(Event.BookingMode.MODE_B);
        UUID zoneId = first.getZone().getId();

        BookingView booking = service.requestZone(vendor.getId(), event.getId(),
                zoneRequest(zoneId, second.getId(), first.getId()));
        entityManager.flush();

        assertThat(booking.status()).isEqualTo(Booking.Status.PENDING_APPROVAL);
        assertThat(booking.boothCode()).isNull();
        assertThat(booking.preferredBoothList()).extracting(BookingView.PreferredBooth::code)
                .containsExactly("A2", "A1");
        assertThat(available()).isEqualTo(1);
        // คนอื่นอยากได้บูธเดียวกันได้ เพราะไม่ได้ล็อก
        assertThat(service.requestZone(other.getId(), event.getId(), zoneRequest(zoneId, second.getId())).status())
                .isEqualTo(Booking.Status.PENDING_APPROVAL);
        UserAccount late = account(RegisterRequest.Role.VENDOR);
        assertThatThrownBy(() -> service.requestZone(late.getId(), event.getId(),
                zoneRequest(zoneId, first.getId()))).hasMessageContaining("โซนนี้เต็มแล้ว");
        assertThatThrownBy(() -> service.requestZone(vendor.getId(), event.getId(),
                zoneRequest(zoneId, first.getId()))).hasMessageContaining("1 บูธต่อ 1 งาน");

        // ผู้เยี่ยมชมเห็นตำแหน่งบูธ แต่ยังไม่เห็นสถานะเพราะยังไม่มีบูธที่จัดสรร
        assertThat(floorPlanService.view(event.getId(), false).boothList())
                .extracting(FloorPlan.Booth::state).containsOnlyNulls();
        assertThat(floorPlanService.view(event.getId(), true).boothList())
                .extracting(FloorPlan.Booth::state)
                .containsOnly(FloorPlan.BoothState.AVAILABLE);
    }

    @Test
    void zoneBookingRejectsBadChoices() {
        UUID zoneId = first.getZone().getId();
        assertThatThrownBy(() -> service.requestZone(vendor.getId(), event.getId(),
                zoneRequest(zoneId, first.getId()))).hasMessageContaining("เลือกบูธจากผัง");
        event.setBookingMode(Event.BookingMode.MODE_B);
        EventZone otherZone = new EventZone();
        otherZone.setEvent(event);
        otherZone.setName("B");
        otherZone.setPrice(BigDecimal.TEN);
        entityManager.persist(otherZone);
        EventBooth outside = booth(otherZone, "B1");

        assertThatThrownBy(() -> service.requestZone(vendor.getId(), event.getId(), zoneRequest(zoneId)))
                .hasMessageContaining("1 ถึง 3");
        assertThatThrownBy(() -> service.requestZone(vendor.getId(), event.getId(),
                zoneRequest(zoneId, first.getId(), first.getId()))).hasMessageContaining("ซ้ำกัน");
        assertThatThrownBy(() -> service.requestZone(vendor.getId(), event.getId(),
                zoneRequest(zoneId, outside.getId()))).hasMessageContaining("อยู่ในโซนที่เลือก");
        assertThatThrownBy(() -> service.requestZone(vendor.getId(), event.getId(),
                new BookingRequest(null, zoneId, List.of(first.getId()), " ", null)))
                .hasMessageContaining("ประเภทสินค้า");
        first.setStatus(EventBooth.Status.DISABLED);
        assertThatThrownBy(() -> service.requestZone(vendor.getId(), event.getId(),
                zoneRequest(zoneId, first.getId()))).hasMessageContaining("ไม่เปิดให้จอง");
    }

    private static BookingRequest zoneRequest(UUID zoneId, UUID... preference) {
        return new BookingRequest(null, zoneId, List.of(preference), "อาหาร", null);
    }

    private FloorPlan.BoothState state(String code) {
        return floorPlanService.view(event.getId(), false).boothList().stream()
                .filter(booth -> booth.code().equals(code))
                .findFirst().orElseThrow().state();
    }

    private long available() {
        return discoveryService.detail(event.getId()).event().availableBoothCount();
    }

    private EventBooth booth(EventZone zone, String code) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(new BigDecimal("2.00"));
        booth.setDepthM(new BigDecimal("2.00"));
        entityManager.persist(booth);
        return booth;
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
