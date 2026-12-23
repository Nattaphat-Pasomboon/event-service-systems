package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.dto.EventCancelResult;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.repository.RefundHistoryRepository;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.refund.service.RefundNotice;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static com.event.backend.modules.payment.PaymentFixture.invoiceOf;
import static com.event.backend.modules.payment.PaymentFixture.pending;
import static com.event.backend.modules.payment.PaymentFixture.rejected;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventCancellationServiceTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final RefundRepository refundRepository = mock(RefundRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final com.event.backend.modules.audit.service.AuditLogService auditLogService =
            mock(com.event.backend.modules.audit.service.AuditLogService.class);
    private final EventCancellationService service = new EventCancellationService(eventRepository, bookingRepository,
            paymentRepository, refundRepository, mock(RefundHistoryRepository.class), publisher, auditLogService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
    private final Booking booking = billable(now.minusDays(3));
    private final Event event = booking.getEvent();
    private final UUID organizerId = event.getOrganizer().getId();

    {
        event.setStatus(Event.Status.OPEN);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
        event.setEndDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(12));
        when(eventRepository.findByIdForUpdate(event.getId())).thenReturn(Optional.of(event));
        when(bookingRepository.findByEventForUpdate(event.getId(), Booking.OPEN_STATUS))
                .thenReturn(List.of(booking));
        when(paymentRepository.findByBookingIdIn(any())).thenReturn(List.of());
    }

    @Test
    void cancellingKeepsTheEventAndRecordsReasonAndTime() {
        EventCancelResult result = cancel("  ฝนตกหนัก พื้นที่น้ำท่วม  ");

        assertThat(event.getStatus()).isEqualTo(Event.Status.CANCELLED);
        assertThat(event.getCancelReason()).isEqualTo("ฝนตกหนัก พื้นที่น้ำท่วม");
        assertThat(event.getCancelledAt()).isNotNull();
        assertThat(result.status()).isEqualTo(Event.Status.CANCELLED);
        assertThat(result.cancelledBooking()).isEqualTo(1);
        verify(eventRepository).save(event);
        verify(eventRepository, never()).delete(any());
        verify(auditLogService).recordEventAction(org.mockito.ArgumentMatchers.eq(event.getOrganizer()),
                org.mockito.ArgumentMatchers.eq(event.getId()), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(com.event.backend.modules.audit.service.AuditLogService.EventAction.EVENT_CANCEL),
                org.mockito.ArgumentMatchers.contains("ฝนตกหนัก"));
    }

    @Test
    void reasonIsRequired() {
        for (String blank : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> cancel(blank)).isInstanceOf(BusinessException.class)
                    .hasMessageContaining("เหตุผล");
        }
        assertThat(event.getStatus()).isEqualTo(Event.Status.OPEN);
        verify(publisher, never()).publishEvent(any(RefundNotice.class));
    }

    @Test
    void unpaidBookingIsCancelledWithoutRefund() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);

        EventCancelResult result = cancel("ยกเลิก");

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(booking.getReason()).isEqualTo("ผู้จัดงานยกเลิกงาน: ยกเลิก");
        assertThat(result.refundCount()).isZero();
        assertThat(result.refundTotal()).isEqualByComparingTo("0");
        assertThat(result.refundDueAt()).isNull();
        verify(refundRepository, never()).save(any());
        assertThat(notice().refundAmount()).isNull();
    }

    @Test
    void paidBookingGetsFullRefundDueInSevenBusinessDays() {
        booking.setStatus(Booking.Status.PAID);
        Invoice invoice = invoiceOf(booking, now.minusDays(1));
        history(confirmed(invoice, 1, "1500.00"));

        EventCancelResult result = cancel("ยกเลิก");

        Refund refund = saved();
        assertThat(refund.getBooking()).isSameAs(booking);
        assertThat(refund.getAmount()).isEqualByComparingTo("1500.00");
        assertThat(refund.getUnverifiedAmount()).isEqualByComparingTo("0");
        assertThat(refund.getStatus()).isEqualTo(Refund.Status.PENDING);
        assertThat(refund.getDueAt()).isEqualTo(BusinessDay.add(refund.getCreatedAt(), 7));
        assertThat(result.refundCount()).isEqualTo(1);
        assertThat(result.refundTotal()).isEqualByComparingTo("1500.00");
        assertThat(result.refundDueAt()).isEqualTo(refund.getDueAt());
        assertThat(notice().refundAmount()).isEqualByComparingTo("1500.00");
    }

    @Test
    void partialPaymentFromRejectedSlipIsRefunded() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        Invoice invoice = invoiceOf(booking, now.plusDays(1));
        history(rejected(invoice, 1, "1000.00", "1000.00", now.minusDays(1), event.getOrganizer()));

        cancel("ยกเลิก");

        assertThat(saved().getAmount()).isEqualByComparingTo("1000.00");
        assertThat(saved().getUnverifiedAmount()).isEqualByComparingTo("0");
    }

    @Test
    void pendingSlipCountsAsRefundAndIsMarkedUnverified() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        Invoice invoice = invoiceOf(booking, now.plusDays(1));
        history(rejected(invoice, 1, "1000.00", "900.00", now.minusDays(1), event.getOrganizer()),
                pending(invoice, 2, "600.00", now.minusHours(1)));

        cancel("ยกเลิก");

        assertThat(saved().getAmount()).isEqualByComparingTo("1500.00");
        assertThat(saved().getUnverifiedAmount()).isEqualByComparingTo("600.00");
    }

    @Test
    void uncheckedSlipCountsNoMoreThanWhatIsStillOwed() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        Invoice invoice = invoiceOf(booking, now.plusDays(1));
        history(rejected(invoice, 1, "1000.00", "900.00", now.minusDays(1), event.getOrganizer()),
                pending(invoice, 2, "99999999.99", now.minusHours(1)));

        cancel("ยกเลิก");

        assertThat(saved().getAmount()).isEqualByComparingTo("1500.00");
        assertThat(saved().getUnverifiedAmount()).isEqualByComparingTo("600.00");
        assertThat(notice().unverifiedAmount()).isEqualByComparingTo("600.00");
    }

    @Test
    void rejectedSlipWithNothingVerifiedNeedsNoRefund() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        Invoice invoice = invoiceOf(booking, now.plusDays(1));
        history(rejected(invoice, 1, "1500.00", "0.00", now.minusDays(1), event.getOrganizer()));

        assertThat(cancel("ยกเลิก").refundCount()).isZero();
    }

    @Test
    void draftAndPendingApprovalAndClosedEventsCanBeCancelledToo() {
        for (Event.Status status : new Event.Status[]{Event.Status.DRAFT, Event.Status.PENDING_APPROVAL,
                Event.Status.CLOSED}) {
            event.setStatus(status);
            assertThat(cancel("ยกเลิก").status()).isEqualTo(Event.Status.CANCELLED);
        }
    }

    @Test
    void cancelledOrFinishedEventCannotBeCancelled() {
        for (Event.Status status : new Event.Status[]{Event.Status.CANCELLED, Event.Status.COMPLETED}) {
            event.setStatus(status);
            assertConflict(() -> cancel("ยกเลิก"));
        }
        event.setStatus(Event.Status.CLOSED);
        event.setEndDate(LocalDate.now(BackendApplication.TIME_ZONE).minusDays(1));
        assertConflict(() -> cancel("ยกเลิก"));
        verify(bookingRepository, never()).findByEventForUpdate(any(), any());
    }

    @Test
    void eventOnItsLastDayCanStillBeCancelled() {
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).minusDays(1));
        event.setEndDate(LocalDate.now(BackendApplication.TIME_ZONE));

        assertThat(cancel("ยกเลิก").status()).isEqualTo(Event.Status.CANCELLED);
    }

    @Test
    void anotherOrganizerGetsNotFound() {
        assertThatThrownBy(() -> service.cancel(UUID.randomUUID(), event.getId(), "ยกเลิก"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(event.getStatus()).isEqualTo(Event.Status.OPEN);
    }

    @Test
    void eventWithoutBookingsCancelsAndSendsNothing() {
        when(bookingRepository.findByEventForUpdate(event.getId(), Booking.OPEN_STATUS)).thenReturn(List.of());

        EventCancelResult result = cancel("ยกเลิก");

        assertThat(result.cancelledBooking()).isZero();
        verify(paymentRepository, never()).findByBookingIdIn(any());
        verify(publisher, never()).publishEvent(any(RefundNotice.class));
    }

    private EventCancelResult cancel(String reason) {
        return service.cancel(organizerId, event.getId(), reason);
    }

    private void history(Payment... payment) {
        when(paymentRepository.findByBookingIdIn(any())).thenReturn(List.of(payment));
    }

    private Payment confirmed(Invoice invoice, int attempt, String amount) {
        Payment payment = pending(invoice, attempt, amount, now.minusDays(2));
        payment.setStatus(Payment.Status.CONFIRMED);
        payment.setVerifiedAmount(new BigDecimal(amount));
        return payment;
    }

    private Refund saved() {
        ArgumentCaptor<Refund> captor = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        return captor.getValue();
    }

    private RefundNotice notice() {
        ArgumentCaptor<RefundNotice> captor = ArgumentCaptor.forClass(RefundNotice.class);
        verify(publisher).publishEvent(captor.capture());
        return captor.getValue();
    }

    private static void assertConflict(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }
}
