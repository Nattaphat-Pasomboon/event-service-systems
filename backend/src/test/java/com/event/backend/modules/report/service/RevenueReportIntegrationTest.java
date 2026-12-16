package com.event.backend.modules.report.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.report.dto.RevenueReport;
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
class RevenueReportIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Autowired
    RevenueReportService service;
    @Autowired
    TakeoverService takeoverService;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anOrganizerGetsOnlyTheirOwnRowsFilteredByDayMonthAndYear() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        UserAccount other = account(RegisterRequest.Role.ORGANIZER);
        Event event = event(organizer);
        Event foreign = event(other);
        EventZone zone = zone(event);
        // จ่ายแล้ว 10 ธ.ค. ใช้บูธ, ยังไม่จ่าย ออกใบแจ้งหนี้ 20 ธ.ค. ใช้โซน (โหมด B ยังไม่จัดสรร), จ่ายเมื่อปีก่อน
        invoice(event, zone, booth(event, zone, "A1"), Booking.Status.PAID, LocalDateTime.of(2026, 12, 1, 9, 0),
                new BigDecimal("1500.00"), new BigDecimal("1500.00"), LocalDateTime.of(2026, 12, 10, 14, 30));
        invoice(event, zone, null, Booking.Status.AWAITING_PAYMENT, LocalDateTime.of(2026, 12, 20, 9, 0),
                new BigDecimal("2000.00"), null, null);
        invoice(event, zone, booth(event, zone, "A2"), Booking.Status.PAID, LocalDateTime.of(2025, 5, 1, 9, 0),
                new BigDecimal("900.00"), new BigDecimal("900.00"), LocalDateTime.of(2025, 5, 2, 9, 0));
        invoice(foreign, zone(foreign), null, Booking.Status.PAID, LocalDateTime.of(2026, 12, 1, 9, 0),
                new BigDecimal("777.00"), new BigDecimal("777.00"), LocalDateTime.of(2026, 12, 10, 9, 0));
        entityManager.flush();
        actAs(organizer, "ROLE_ORGANIZER");

        RevenueReport day = service.build(organizer.getId(), null, RevenueReportService.Period.DAY, DAY);
        RevenueReport month = service.build(organizer.getId(), organizer.getId(),
                RevenueReportService.Period.MONTH, DAY);
        RevenueReport year = service.build(organizer.getId(), null, RevenueReportService.Period.YEAR, DAY);

        assertThat(day.rows()).hasSize(1);
        assertThat(day.rows().get(0).space()).isEqualTo("A1");
        assertThat(day.rows().get(0).status()).isEqualTo("ชำระแล้ว");
        assertThat(day.rows().get(0).paidAt()).isEqualTo(LocalDateTime.of(2026, 12, 10, 14, 30));
        assertThat(month.rows()).hasSize(2);
        assertThat(month.rows().get(1).space()).isEqualTo("โซน A");
        assertThat(month.rows().get(1).status()).isEqualTo("รอชำระ");
        assertThat(month.rows().get(1).outstanding()).isEqualByComparingTo("2000.00");
        assertThat(month.totalRent()).isEqualByComparingTo("3500.00");
        assertThat(month.totalPaid()).isEqualByComparingTo("1500.00");
        assertThat(month.totalOutstanding()).isEqualByComparingTo("2000.00");
        assertThat(month.rows().get(1).cumulativePaid()).isEqualByComparingTo("1500.00");
        assertThat(year.rows()).hasSize(2);
        assertThat(service.build(organizer.getId(), null, RevenueReportService.Period.YEAR, LocalDate.of(2025, 6, 1))
                .rows()).hasSize(1);
    }

    @Test
    void cancelledAndExpiredBookingsAreNotCounted() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        Event event = event(organizer);
        EventZone zone = zone(event);
        invoice(event, zone, null, Booking.Status.CANCELLED, LocalDateTime.of(2026, 12, 2, 9, 0),
                new BigDecimal("1000.00"), null, null);
        invoice(event, zone, null, Booking.Status.EXPIRED, LocalDateTime.of(2026, 12, 3, 9, 0),
                new BigDecimal("1000.00"), null, null);
        entityManager.flush();
        actAs(organizer, "ROLE_ORGANIZER");

        assertThat(service.build(organizer.getId(), null, RevenueReportService.Period.MONTH, DAY).rows()).isEmpty();
    }

    @Test
    void anOrganizerCannotReadAnotherOrganizersReport() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        UserAccount other = account(RegisterRequest.Role.ORGANIZER);
        entityManager.flush();
        actAs(organizer, "ROLE_ORGANIZER");

        assertThatThrownBy(() -> service.build(organizer.getId(), other.getId(), RevenueReportService.Period.MONTH, DAY))
                .isInstanceOf(BusinessException.class).hasMessage("ดูรายงานของผู้จัดงานคนอื่นไม่ได้");
    }

    @Test
    void anAdminSeesOnlyTheEventsItTakesOverAndEveryReadIsAudited() {
        UserAccount admin = account(RegisterRequest.Role.VENDOR);
        admin.setRole(UserAccount.Role.ADMIN);
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        Event taken = event(organizer);
        Event notTaken = event(organizer);
        invoice(taken, zone(taken), null, Booking.Status.PAID, LocalDateTime.of(2026, 12, 1, 9, 0),
                new BigDecimal("1500.00"), new BigDecimal("1500.00"), LocalDateTime.of(2026, 12, 10, 9, 0));
        invoice(notTaken, zone(notTaken), null, Booking.Status.PAID, LocalDateTime.of(2026, 12, 1, 9, 0),
                new BigDecimal("999.00"), new BigDecimal("999.00"), LocalDateTime.of(2026, 12, 10, 9, 0));
        organizer.setStatus(UserAccount.Status.SUSPENDED);
        entityManager.flush();
        actAs(admin, "ROLE_ADMIN");

        assertThatThrownBy(() -> service.build(admin.getId(), organizer.getId(), RevenueReportService.Period.MONTH, DAY))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ต้องดูแลงานของผู้จัดงานคนนี้แทนอยู่");
        assertThatThrownBy(() -> service.build(admin.getId(), null, RevenueReportService.Period.MONTH, DAY))
                .isInstanceOf(BusinessException.class).hasMessage("Admin ต้องระบุ organizerId");

        takeoverService.start(admin.getId(), taken.getId());
        RevenueReport report = service.build(admin.getId(), organizer.getId(), RevenueReportService.Period.MONTH, DAY);

        assertThat(report.rows()).hasSize(1);
        assertThat(report.totalRent()).isEqualByComparingTo("1500.00");
        List<AuditLog> logs = entityManager.createQuery("select a from AuditLog a where a.action = 'REPORT_EXPORT' "
                + "and a.targetId = :id", AuditLog.class).setParameter("id", organizer.getId()).getResultList();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getActor().getId()).isEqualTo(admin.getId());
        assertThat(logs.get(0).getDetail()).contains("รายเดือน 2026-12").contains("rows 1");

        organizer.setStatus(UserAccount.Status.ACTIVE);
        entityManager.flush();
        assertThatThrownBy(() -> service.build(admin.getId(), organizer.getId(), RevenueReportService.Period.MONTH, DAY))
                .isInstanceOf(BusinessException.class);
    }

    private void actAs(UserAccount user, String authority) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                user.getId(), null, List.of(new SimpleGrantedAuthority(authority))));
    }

    private Event event(UserAccount organizer) {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานรายงาน " + event.getCode());
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(30));
        event.setEndDate(event.getStartDate());
        event.setStatus(Event.Status.OPEN);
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
        entityManager.persist(booth);
        return booth;
    }

    private void invoice(Event event, EventZone zone, EventBooth booth, Booking.Status status, LocalDateTime issuedAt,
                         BigDecimal total, BigDecimal paid, LocalDateTime paidAt) {
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setVendor(vendor);
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(issuedAt.minusDays(1));
        booking.setDecidedAt(issuedAt);
        entityManager.persist(booking);
        Invoice invoice = new Invoice();
        invoice.setNumber("INV-9" + UUID.randomUUID().toString().substring(0, 15));
        invoice.setBooking(booking);
        invoice.setIssuedBy(Invoice.IssuedBy.ORGANIZER);
        invoice.setIssuedAt(issuedAt);
        invoice.setDueAt(issuedAt.plusDays(5));
        invoice.setSubtotal(total);
        invoice.setVatRate(BigDecimal.ZERO);
        invoice.setVatAmount(BigDecimal.ZERO);
        invoice.setTotal(total);
        entityManager.persist(invoice);
        if (paid != null) {
            Payment payment = new Payment();
            payment.setInvoice(invoice);
            payment.setAttemptNo(1);
            payment.setAmount(paid);
            payment.setVerifiedAmount(paid);
            payment.setSlipKey("payment-slip/test");
            payment.setStatus(Payment.Status.CONFIRMED);
            payment.setSubmittedAt(paidAt.minusHours(1));
            payment.setReviewedAt(paidAt);
            payment.setReviewedBy(event.getOrganizer());
            entityManager.persist(payment);
        }
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้ใช้ " + role, "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
