package com.event.backend.modules.dashboard.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.dashboard.dto.DashboardView;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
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
class DashboardIntegrationTest {

    @Autowired
    DashboardService service;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    @Test
    void everyRoleSeesItsOwnSummary() {
        UserAccount admin = account(RegisterRequest.Role.VENDOR);
        admin.setRole(UserAccount.Role.ADMIN);
        entityManager.flush();
        DashboardView.Admin before = service.of(admin.getId()).admin();

        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        UserAccount other = account(RegisterRequest.Role.VENDOR);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานแดชบอร์ด");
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
        EventBooth first = booth(event, zone, "A1", EventBooth.Status.AVAILABLE);
        EventBooth second = booth(event, zone, "A2", EventBooth.Status.AVAILABLE);
        booth(event, zone, "A3", EventBooth.Status.DISABLED);
        Booking waiting = booking(event, zone, first, vendor, Booking.Status.AWAITING_PAYMENT, now);
        booking(event, zone, second, other, Booking.Status.PENDING_APPROVAL, now);
        Invoice invoice = invoice(waiting, now);
        Payment slip = new Payment();
        slip.setInvoice(invoice);
        slip.setAttemptNo(1);
        slip.setAmount(new BigDecimal("500.00"));
        slip.setVerifiedAmount(new BigDecimal("500.00"));
        slip.setSlipKey("payment-slip/test");
        slip.setStatus(Payment.Status.REJECTED);
        slip.setSubmittedAt(now);
        slip.setReviewedAt(now);
        slip.setReviewedBy(organizer);
        slip.setRejectReason("ยอดไม่ครบ");
        entityManager.persist(slip);
        entityManager.flush();

        DashboardView.Admin admin2 = service.of(admin.getId()).admin();
        assertThat(admin2.users().total()).isEqualTo(before.users().total() + 3);
        assertThat(admin2.users().organizers()).isEqualTo(before.users().organizers() + 1);
        assertThat(admin2.users().vendors()).isEqualTo(before.users().vendors() + 2);
        assertThat(admin2.events().total()).isEqualTo(before.events().total() + 1);
        assertThat(admin2.events().open()).isEqualTo(before.events().open() + 1);

        DashboardView organizerView = service.of(organizer.getId());
        assertThat(organizerView.admin()).isNull();
        assertThat(organizerView.vendor()).isNull();
        DashboardView.Organizer own = organizerView.organizer();
        assertThat(own.eventsTotal()).isEqualTo(1);
        assertThat(own.eventsOpen()).isEqualTo(1);
        assertThat(own.booths()).isEqualTo(new DashboardView.Booths(3, 2, 0, 1));
        assertThat(own.vendorsBooked()).isEqualTo(2);
        assertThat(own.revenue().total()).isEqualByComparingTo("1500.00");
        assertThat(own.revenue().received()).isEqualByComparingTo("500.00");
        assertThat(own.revenue().outstanding()).isEqualByComparingTo("1000.00");
        assertThat(own.todo().bookingsToReview()).isEqualTo(1);
        assertThat(own.todo().slipsToReview()).isZero();
        assertThat(own.todo().bookingsToAllocate()).isZero();

        DashboardView.Vendor mine = service.of(vendor.getId()).vendor();
        assertThat(mine.bookings()).containsEntry("AWAITING_PAYMENT", 1L).containsEntry("PAID", 0L)
                .containsEntry("EXPIRED", 0L);
        assertThat(mine.paid()).isEqualByComparingTo("500.00");
        assertThat(mine.outstanding()).isEqualByComparingTo("1000.00");
        assertThat(mine.upcomingEvents()).isZero();

        DashboardView.Vendor others = service.of(other.getId()).vendor();
        assertThat(others.bookings()).containsEntry("PENDING_APPROVAL", 1L);
        assertThat(others.paid()).isEqualByComparingTo("0");
        assertThat(others.outstanding()).isEqualByComparingTo("0");
    }

    @Test
    void cancelledEventsAndUnallocatedZoneBookingsDoNotInflateTheNumbers() {
        UserAccount admin = account(RegisterRequest.Role.VENDOR);
        admin.setRole(UserAccount.Role.ADMIN);
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        entityManager.flush();
        long adminBefore = service.of(admin.getId()).admin().attention().escalatedSlips();
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานที่ถูกยกเลิก");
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
        booth(event, zone, "A1", EventBooth.Status.AVAILABLE);
        booth(event, zone, "A2", EventBooth.Status.AVAILABLE);
        Booking zoneBooking = booking(event, zone, null, vendor, Booking.Status.AWAITING_PAYMENT, now);
        entityManager.flush();

        assertThat(service.of(organizer.getId()).organizer().booths()).isEqualTo(new DashboardView.Booths(2, 0, 1, 0));
        assertThat(service.of(organizer.getId()).organizer().todo().bookingsToAllocate()).isEqualTo(1);

        Payment slip = new Payment();
        slip.setInvoice(invoice(zoneBooking, now));
        slip.setAttemptNo(1);
        slip.setAmount(new BigDecimal("1500.00"));
        slip.setSlipKey("payment-slip/test");
        slip.setStatus(Payment.Status.PENDING);
        slip.setSubmittedAt(now.minusDays(5));
        slip.setAdminNotifiedAt(now);
        entityManager.persist(slip);
        entityManager.flush();
        assertThat(service.of(admin.getId()).admin().attention().escalatedSlips()).isEqualTo(adminBefore + 1);
        assertThat(service.of(vendor.getId()).vendor().slipsAwaitingReview()).isEqualTo(1);

        event.setStatus(Event.Status.CANCELLED);
        entityManager.flush();
        assertThat(service.of(admin.getId()).admin().attention().escalatedSlips()).isEqualTo(adminBefore);
        assertThat(service.of(vendor.getId()).vendor().slipsAwaitingReview()).isZero();
    }

    @Test
    void anOrganizerWithNoDataGetsZerosNotNulls() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        entityManager.flush();

        DashboardView.Organizer own = service.of(organizer.getId()).organizer();

        assertThat(own.eventsTotal()).isZero();
        assertThat(own.booths()).isEqualTo(new DashboardView.Booths(0, 0, 0, 0));
        assertThat(own.revenue().total()).isEqualByComparingTo("0");
        assertThat(own.revenue().outstanding()).isEqualByComparingTo("0");
    }

    private EventBooth booth(Event event, EventZone zone, String code, EventBooth.Status status) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        booth.setStatus(status);
        entityManager.persist(booth);
        return booth;
    }

    private Booking booking(Event event, EventZone zone, EventBooth booth, UserAccount vendor,
                            Booking.Status status, LocalDateTime now) {
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setVendor(vendor);
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(now.minusDays(1));
        booking.setDecidedAt(now);
        entityManager.persist(booking);
        return booking;
    }

    private Invoice invoice(Booking booking, LocalDateTime now) {
        Invoice invoice = new Invoice();
        invoice.setNumber("INV-9" + UUID.randomUUID().toString().substring(0, 15));
        invoice.setBooking(booking);
        invoice.setIssuedBy(Invoice.IssuedBy.ORGANIZER);
        invoice.setIssuedAt(now);
        invoice.setDueAt(now.plusDays(5));
        invoice.setSubtotal(new BigDecimal("1500.00"));
        invoice.setVatRate(BigDecimal.ZERO);
        invoice.setVatAmount(BigDecimal.ZERO);
        invoice.setTotal(new BigDecimal("1500.00"));
        entityManager.persist(invoice);
        return invoice;
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
