package com.event.backend.modules.takeover;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.controller.BookingReviewController;
import com.event.backend.modules.booking.dto.BookingDecision;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.controller.PaymentController;
import com.event.backend.modules.payment.dto.PaymentVerify;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.takeover.service.TakeoverService;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** ให้ Admin ทำงานผ่าน controller และ service จริงบนงานของผู้จัดงานที่ถูกระงับ ไม่ใช่แค่ตัวตรวจสิทธิ์ */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class TakeoverEndToEndTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @Autowired
    BookingReviewController bookingController;
    @Autowired
    PaymentController paymentController;
    @Autowired
    TakeoverService takeoverService;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;
    @MockitoBean
    EncryptedFileStore fileStore;

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anAdminRejectsABookingVerifiesAndOpensASlipOnASuspendedOrganizersEvent() {
        UserAccount admin = account(RegisterRequest.Role.VENDOR);
        admin.setRole(UserAccount.Role.ADMIN);
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER);
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        Event event = event(organizer);
        EventZone zone = zone(event);
        Booking pending = booking(event, zone, vendor, Booking.Status.PENDING_APPROVAL);
        Booking waiting = booking(event, zone, account(RegisterRequest.Role.VENDOR), Booking.Status.AWAITING_PAYMENT);
        Payment slip = slip(waiting, organizer);
        organizer.setStatus(UserAccount.Status.SUSPENDED);
        entityManager.flush();
        when(fileStore.get("payment-slip/test")).thenReturn(PNG);
        actAs(admin);

        // ยังไม่เริ่มดูแล ทำแทนไม่ได้ทุกทาง
        assertThatThrownBy(() -> bookingController.decide(admin.getId(), pending.getId(),
                new BookingDecision(BookingDecision.Decision.REJECT, "บูธเต็ม")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ต้องเริ่มดูแลงานนี้แทนก่อน");
        assertThatThrownBy(() -> paymentController.slip(admin.getId(), slip.getId()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ต้องเริ่มดูแลงานนี้แทนก่อน");

        takeoverService.start(admin.getId(), event.getId());

        assertThat(bookingController.decide(admin.getId(), pending.getId(),
                new BookingDecision(BookingDecision.Decision.REJECT, "บูธเต็ม")).data().status())
                .isEqualTo(Booking.Status.REJECTED);
        ResponseEntity<byte[]> opened = paymentController.slip(admin.getId(), slip.getId());
        assertThat(opened.getBody()).isEqualTo(PNG);
        assertThat(paymentController.verify(admin.getId(), slip.getId(),
                new PaymentVerify(PaymentVerify.Decision.REJECT, "ยอดไม่ตรง", null)).data().status())
                .isEqualTo(Payment.Status.REJECTED);
        assertThat(paymentController.list(admin.getId(), null, event.getId(), 0, 20).data().itemList()).hasSize(1);
        assertThatThrownBy(() -> paymentController.list(admin.getId(), null, null, 0, 20))
                .isInstanceOf(BusinessException.class).hasMessage("Admin ต้องระบุ eventId ของงานที่ดูแลแทน");

        // ผู้กระทำใน Audit Log คือ Admin ตัวจริงทุกแถว
        List<String> actors = entityManager.createQuery("select a.actor.id || ':' || a.action from AuditLog a "
                        + "where a.targetId = :event and a.action like 'TAKEOVER%' order by a.id", String.class)
                .setParameter("event", event.getId()).getResultList();
        assertThat(actors).hasSize(5).allSatisfy(row -> assertThat(row).startsWith(admin.getId().toString()));
    }

    private void actAs(UserAccount user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private Event event(UserAccount organizer) {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานที่ผู้จัดงานถูกระงับ");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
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

    private Booking booking(Event event, EventZone zone, UserAccount vendor, Booking.Status status) {
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setVendor(vendor);
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE).minusDays(1));
        entityManager.persist(booking);
        return booking;
    }

    private Payment slip(Booking booking, UserAccount organizer) {
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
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
        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setAttemptNo(1);
        payment.setAmount(new BigDecimal("1500.00"));
        payment.setSlipKey("payment-slip/test");
        payment.setStatus(Payment.Status.PENDING);
        payment.setSubmittedAt(now);
        entityManager.persist(payment);
        return payment;
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้ใช้", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
