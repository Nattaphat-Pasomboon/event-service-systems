package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.dto.FloorPlan;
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
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class PublicLayoutIntegrationTest {

    @Autowired
    FloorPlanService floorPlanService;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    @Test
    void modeBShowsPositionsToVisitorsButStatusAndShopOnlyForAllocatedBooths() {
        Event event = event(Event.BookingMode.MODE_B);
        EventZone zone = zone(event);
        EventBooth paid = booth(event, zone, "A1");
        EventBooth waiting = booth(event, zone, "A2");
        booth(event, zone, "A3");
        booking(event, zone, paid, account(), Booking.Status.PAID);
        booking(event, zone, waiting, account(), Booking.Status.AWAITING_PAYMENT);
        // คำขอที่ยังไม่ได้บูธ ต้องไม่ทำให้บูธไหนดูถูกจอง
        booking(event, zone, null, account(), Booking.Status.PENDING_APPROVAL);
        entityManager.flush();

        Map<String, FloorPlan.Booth> visitor = byCode(floorPlanService.view(event.getId(), false));

        assertThat(visitor).hasSize(3);
        assertThat(visitor.get("A1").state()).isEqualTo(FloorPlan.BoothState.BOOKED);
        assertThat(visitor.get("A1").shopName()).isEqualTo("ร้าน");
        assertThat(visitor.get("A2").state()).isEqualTo(FloorPlan.BoothState.RESERVED);
        assertThat(visitor.get("A2").shopName()).isNull();
        assertThat(visitor.get("A3").state()).isNull();
        assertThat(visitor.get("A3").shopName()).isNull();
        assertThat(visitor.values()).allSatisfy(booth -> {
            assertThat(booth.posX()).isNotNull();
            assertThat(booth.zoneName()).isEqualTo("A");
        });
        // ผู้ค้าที่ล็อกอินเห็นสถานะครบ
        assertThat(byCode(floorPlanService.view(event.getId(), true)).get("A3").state())
                .isEqualTo(FloorPlan.BoothState.AVAILABLE);
    }

    @Test
    void modeAShowsAvailableAndBookedWithShopNameOnlyForPaidBooths() {
        Event event = event(Event.BookingMode.MODE_A);
        EventZone zone = zone(event);
        EventBooth paid = booth(event, zone, "A1");
        EventBooth pending = booth(event, zone, "A2");
        booth(event, zone, "A3");
        booking(event, zone, paid, account(), Booking.Status.PAID);
        booking(event, zone, pending, account(), Booking.Status.PENDING_APPROVAL);
        entityManager.flush();

        Map<String, FloorPlan.Booth> visitor = byCode(floorPlanService.view(event.getId(), false));

        assertThat(visitor.get("A1").state()).isEqualTo(FloorPlan.BoothState.BOOKED);
        assertThat(visitor.get("A1").shopName()).isEqualTo("ร้าน");
        assertThat(visitor.get("A2").state()).isEqualTo(FloorPlan.BoothState.RESERVED);
        assertThat(visitor.get("A2").shopName()).isNull();
        assertThat(visitor.get("A3").state()).isEqualTo(FloorPlan.BoothState.AVAILABLE);
    }

    private static Map<String, FloorPlan.Booth> byCode(FloorPlan plan) {
        return plan.boothList().stream().collect(Collectors.toMap(FloorPlan.Booth::code, Function.identity()));
    }

    private Event event(Event.BookingMode mode) {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานผังสาธารณะ");
        event.setOrganizer(organizer);
        event.setBookingMode(mode);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
        event.setEndDate(event.getStartDate());
        event.setStatus(Event.Status.OPEN);
        event.setLayoutPublishedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(event);
        return event;
    }

    private EventZone zone(Event event) {
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
        return zone;
    }

    private EventBooth booth(Event event, EventZone zone, String code) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        booth.setPosX(1);
        booth.setPosY(1);
        entityManager.persist(booth);
        return booth;
    }

    private void booking(Event event, EventZone zone, EventBooth booth, UserAccount vendor, Booking.Status status) {
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setVendor(vendor);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        booking.setDecidedAt(booking.getSubmittedAt());
        entityManager.persist(booking);
    }

    private UserAccount account() {
        return account(RegisterRequest.Role.VENDOR);
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
