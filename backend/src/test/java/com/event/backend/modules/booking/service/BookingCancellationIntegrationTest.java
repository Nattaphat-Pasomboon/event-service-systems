package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.dto.CancellationResult;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventCancellationRule;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.service.InvoiceService;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.refund.dto.RefundView;
import com.event.backend.modules.refund.service.RefundService;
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
class BookingCancellationIntegrationTest {

    @Autowired
    BookingCancellationService service;
    @Autowired
    InvoiceService invoiceService;
    @Autowired
    RefundService refundService;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    @Test
    void cancellingAPaidBookingFreesTheBoothAndLeavesAVisibleRefund() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        UserAccount other = account(RegisterRequest.Role.VENDOR);
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานยกเลิก");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
        event.setEndDate(event.getStartDate());
        event.setStatus(Event.Status.OPEN);
        entityManager.persist(event);
        EventCancellationRule rule = new EventCancellationRule();
        rule.setEvent(event);
        rule.setDaysBefore(7);
        rule.setRefundPercent(50);
        entityManager.persist(rule);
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
        Booking booking = booking(event, zone, booth, vendor, Booking.Status.AWAITING_PAYMENT);
        UUID invoiceId = invoiceService.issue(organizer.getId(), booking.getId()).id();
        Payment payment = new Payment();
        payment.setInvoice(entityManager.find(Invoice.class, invoiceId));
        payment.setAttemptNo(1);
        payment.setAmount(new BigDecimal("1500.00"));
        payment.setVerifiedAmount(new BigDecimal("1500.00"));
        payment.setStatus(Payment.Status.CONFIRMED);
        payment.setReviewedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        payment.setReviewedBy(organizer);
        payment.setSlipKey("payment-slip/test.png");
        payment.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(payment);
        booking.setStatus(Booking.Status.PAID);
        entityManager.flush();

        CancellationResult result = service.cancel(vendor.getId(), booking.getId(), "ติดธุระ");
        entityManager.flush();

        assertThat(result.refundPercent()).isEqualTo(50);
        assertThat(result.refundAmount()).isEqualByComparingTo("750.00");
        RefundView refund = refundService.get(vendor.getId(), result.refundId());
        assertThat(refund.amount()).isEqualByComparingTo("750.00");
        assertThat(refund.status().name()).isEqualTo("PENDING");
        assertThat(refundService.get(organizer.getId(), result.refundId()).bookingId()).isEqualTo(booking.getId());
        // บูธว่างแล้ว ผู้ค้ารายอื่นจองบูธเดิมได้โดยไม่ชน unique key ของบูธที่ถูกจองอยู่
        booking(event, zone, booth, other, Booking.Status.PENDING_APPROVAL);
        entityManager.flush();
    }

    private Booking booking(Event event, EventZone zone, EventBooth booth, UserAccount vendor, Booking.Status status) {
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
        entityManager.flush();
        return booking;
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
