package com.event.backend.modules.invoice.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.dto.InvoiceDetail;
import com.event.backend.modules.invoice.dto.OrganizerProfileForm;
import com.event.backend.modules.payment.entity.Payment;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class InvoiceQueryIntegrationTest {

    @Autowired
    InvoiceQueryService queryService;
    @Autowired
    InvoiceService invoiceService;
    @Autowired
    OrganizerProfileService profileService;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    private UserAccount organizer;
    private UserAccount vendor;
    private Booking booking;
    private UUID invoiceId;

    @BeforeEach
    void invoiceOfAVatOrganizer() {
        organizer = account(RegisterRequest.Role.ORGANIZER);
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        vendor = account(RegisterRequest.Role.VENDOR);
        profileService.update(organizer.getId(), new OrganizerProfileForm(true, "1234567890123",
                "กสิกรไทย", "บริษัท ตลาด", "1234567890", "0812345678"));

        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานออกใบแจ้งหนี้");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(30));
        event.setEndDate(event.getStartDate());
        event.setStatus(Event.Status.OPEN);
        entityManager.persist(event);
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
        booking = new Booking();
        booking.setEvent(event);
        booking.setVendor(vendor);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setProductCategory("อาหาร");
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        booking.setDecidedAt(booking.getSubmittedAt());
        entityManager.persist(booking);
        invoiceId = invoiceService.issue(organizer.getId(), booking.getId()).id();
    }

    @Test
    void vendorSeesAmountsAndWhereToPay() {
        InvoiceDetail invoice = queryService.get(vendor.getId(), invoiceId);

        assertThat(invoice.subtotal()).isEqualByComparingTo("1500");
        assertThat(invoice.vatAmount()).isEqualByComparingTo("105");
        assertThat(invoice.total()).isEqualByComparingTo("1605");
        assertThat(invoice.remainingAmount()).isEqualByComparingTo("1605");
        assertThat(invoice.state()).isEqualTo(InvoiceDetail.InvoiceState.UNPAID);
        assertThat(invoice.paymentChannel().bank().accountNumber()).isEqualTo("1234567890");
        assertThat(invoice.paymentChannel().promptPay().qrPayload()).contains("54071605.00");
        assertThat(queryService.get(organizer.getId(), invoiceId).id()).isEqualTo(invoiceId);
        assertThat(queryService.listOfVendor(vendor.getId(), 0, 20).itemList())
                .extracting(InvoiceDetail::id).containsExactly(invoiceId);
        UUID stranger = account(RegisterRequest.Role.VENDOR).getId();
        assertThatThrownBy(() -> queryService.get(stranger, invoiceId)).isInstanceOf(BusinessException.class);
        assertThat(queryService.listOfVendor(stranger, 0, 20).itemList()).isEmpty();
    }

    @Test
    void channelFollowsTheLatestProfileAndHidesWhenNothingShouldBeTransferred() {
        profileService.update(organizer.getId(), new OrganizerProfileForm(true, "1234567890123",
                null, null, null, "0899999999"));
        InvoiceDetail updated = queryService.get(vendor.getId(), invoiceId);
        assertThat(updated.paymentChannel().bank()).isNull();
        assertThat(updated.paymentChannel().promptPay().id()).isEqualTo("0899999999");

        Payment payment = new Payment();
        payment.setInvoice(entityManager.find(com.event.backend.modules.invoice.entity.Invoice.class, invoiceId));
        payment.setAttemptNo(1);
        payment.setAmount(new BigDecimal("1605.00"));
        payment.setSlipKey("payment-slip/test.png");
        payment.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(payment);
        InvoiceDetail waiting = queryService.get(vendor.getId(), invoiceId);
        assertThat(waiting.state()).isEqualTo(InvoiceDetail.InvoiceState.PENDING_REVIEW);
        assertThat(waiting.paymentChannel()).isNull();

        booking.setStatus(Booking.Status.CANCELLED);
        assertThat(queryService.get(vendor.getId(), invoiceId).state())
                .isEqualTo(InvoiceDetail.InvoiceState.CANCELLED);
    }

    @Test
    void channelIsHiddenWhenASlipWouldBeRefused() {
        vendor.setStatus(UserAccount.Status.SUSPENDED);
        assertThat(queryService.get(vendor.getId(), invoiceId).paymentChannel()).isNull();
        vendor.setStatus(UserAccount.Status.ACTIVE);

        booking.getEvent().setStatus(Event.Status.COMPLETED);
        assertThat(queryService.get(vendor.getId(), invoiceId).paymentChannel()).isNull();
        booking.getEvent().setStatus(Event.Status.OPEN);

        entityManager.find(com.event.backend.modules.invoice.entity.Invoice.class, invoiceId)
                .setDueAt(LocalDateTime.now(BackendApplication.TIME_ZONE).minusMinutes(5));
        InvoiceDetail overdue = queryService.get(vendor.getId(), invoiceId);
        assertThat(overdue.state()).isEqualTo(InvoiceDetail.InvoiceState.UNPAID);
        assertThat(overdue.paymentChannel()).isNull();
    }

    @Test
    void profileKeepsAtLeastOnePaymentChannel() {
        assertThatThrownBy(() -> profileService.update(organizer.getId(),
                new OrganizerProfileForm(false, null, null, null, null, null)))
                .hasMessageContaining("อย่างน้อยหนึ่งทาง");
        assertThatThrownBy(() -> profileService.update(organizer.getId(),
                new OrganizerProfileForm(false, null, "กสิกรไทย", null, "1234567890", null)))
                .hasMessageContaining("ให้ครบ");
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
