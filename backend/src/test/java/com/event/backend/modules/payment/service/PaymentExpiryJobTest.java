package com.event.backend.modules.payment.service;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.booking.service.BookingCancellationService;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static com.event.backend.modules.payment.PaymentFixture.invoiceOf;
import static com.event.backend.modules.payment.PaymentFixture.pending;
import static com.event.backend.modules.payment.PaymentFixture.rejected;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentExpiryJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);

    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final InvoiceRepository invoiceRepository = mock(InvoiceRepository.class);
    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final PaymentService paymentService = new PaymentService(paymentRepository, invoiceRepository,
            bookingRepository, null, null, publisher, null,
            org.springframework.transaction.support.TransactionOperations.withoutTransaction(), java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));
    private final BookingCancellationService cancellationService = mock(BookingCancellationService.class);
    private final PaymentExpiryJob job = new PaymentExpiryJob(bookingRepository, invoiceRepository,
            paymentRepository, paymentService, cancellationService, TransactionOperations.withoutTransaction(), java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final Booking booking = billable(NOW.minusDays(6));
    private final Invoice invoice = invoiceOf(booking, NOW.minusHours(1));
    private final UserAccount organizer = booking.getEvent().getOrganizer();

    @Test
    void candidateQueryAsksForUnpaidBookingsPastInvoiceDueWithoutPendingSlip() {
        when(bookingRepository.findIdPaymentOverdue(any(), any(), any(), any())).thenReturn(List.of());

        job.process(NOW);

        verify(bookingRepository).findIdPaymentOverdue(Booking.Status.AWAITING_PAYMENT,
                List.of(Event.Status.OPEN, Event.Status.CLOSED), Payment.Status.PENDING, NOW);
    }

    @Test
    void bookingPastDeadlineWithoutSlipExpires() {
        candidate(List.of());

        job.process(NOW);

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.EXPIRED);
        assertThat(booking.getReason()).isEqualTo(PaymentService.CANCEL_EXPIRED);
        verify(bookingRepository).save(booking);
        verify(publisher).publishEvent(any(PaymentNotice.class));
    }

    @Test
    void expiredBookingTellsTheVendor() {
        candidate(List.of());

        job.process(NOW);

        org.mockito.ArgumentCaptor<Object> event = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(event.capture());
        PaymentNotice notice = (PaymentNotice) event.getValue();
        assertThat(notice.type()).isEqualTo(PaymentNotice.Type.EXPIRED);
        assertThat(notice.recipientEmail()).isEqualTo(booking.getVendor().getEmail());
    }

    @Test
    void slipWaitingForReviewIsNeverCancelled() {
        candidate(List.of(pending(invoice, 1, "1500.00", NOW.minusDays(2))));

        job.process(NOW);

        assertUntouched();
    }

    @Test
    void bookingStillWithinExtendedDeadlineAfterRejectionIsLeftAlone() {
        candidate(List.of(rejected(invoice, 1, "1500.00", "0.00", NOW.minusHours(2), organizer)));

        job.process(NOW);

        assertUntouched();
    }

    @Test
    void partlyPaidBookingExpiresWithRefundAndTheMailMentionsIt() {
        com.event.backend.modules.refund.entity.Refund refund = new com.event.backend.modules.refund.entity.Refund();
        refund.setAmount(new java.math.BigDecimal("500.00"));
        refund.setDueAt(NOW.plusDays(7));
        candidate(List.of(rejected(invoice, 1, "1500.00", "500.00", NOW.minusDays(5), organizer)));
        when(cancellationService.refundExpired(any(), any(), any())).thenReturn(refund);

        job.process(NOW);

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.EXPIRED);
        org.mockito.ArgumentCaptor<Object> event = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(event.capture());
        assertThat(((PaymentNotice) event.getValue()).amount()).isEqualByComparingTo("500.00");
    }

    @Test
    void bookingPastExtendedDeadlineExpires() {
        candidate(List.of(rejected(invoice, 1, "1500.00", "0.00", NOW.minusDays(5), organizer)));

        job.process(NOW);

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.EXPIRED);
    }

    @Test
    void deadlineIsExclusive() {
        Invoice exact = invoiceOf(booking, NOW);
        when(bookingRepository.findIdPaymentOverdue(any(), any(), any(), any())).thenReturn(List.of(booking.getId()));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(invoiceRepository.findByBooking_Id(booking.getId())).thenReturn(Optional.of(exact));
        when(paymentRepository.findByInvoice_IdOrderByAttemptNo(exact.getId())).thenReturn(List.of());

        job.process(NOW);

        assertUntouched();
    }

    @Test
    void bookingThatChangedWhileWaitingForLockIsSkipped() {
        for (int change = 0; change < 4; change++) {
            Booking changed = billable(NOW.minusDays(6));
            Invoice changedInvoice = invoiceOf(changed, NOW.minusHours(1));
            switch (change) {
                case 0 -> changed.setStatus(Booking.Status.PAID);
                case 1 -> changed.setStatus(Booking.Status.CANCELLED);
                case 2 -> changed.getEvent().setStatus(Event.Status.COMPLETED);
                default -> changed.getEvent().setStatus(Event.Status.CANCELLED);
            }
            when(bookingRepository.findIdPaymentOverdue(any(), any(), any(), any()))
                    .thenReturn(List.of(changed.getId()));
            when(bookingRepository.findByIdForUpdate(changed.getId())).thenReturn(Optional.of(changed));
            when(invoiceRepository.findByBooking_Id(changed.getId())).thenReturn(Optional.of(changedInvoice));
            when(paymentRepository.findByInvoice_IdOrderByAttemptNo(changedInvoice.getId())).thenReturn(List.of());

            job.process(NOW);

            verify(bookingRepository, never()).save(changed);
        }
        verifyNoInteractions(publisher);
    }

    @Test
    void missingBookingOrInvoiceIsSkipped() {
        UUID gone = UUID.randomUUID();
        when(bookingRepository.findIdPaymentOverdue(any(), any(), any(), any()))
                .thenReturn(List.of(gone, booking.getId()));
        when(bookingRepository.findByIdForUpdate(gone)).thenReturn(Optional.empty());
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(invoiceRepository.findByBooking_Id(booking.getId())).thenReturn(Optional.empty());

        job.process(NOW);

        assertUntouched();
    }

    @Test
    void oneFailingBookingDoesNotStopTheOthers() {
        Booking broken = billable(NOW.minusDays(6));
        when(bookingRepository.findIdPaymentOverdue(any(), any(), any(), any()))
                .thenReturn(List.of(broken.getId(), booking.getId()));
        when(bookingRepository.findByIdForUpdate(broken.getId())).thenThrow(new IllegalStateException("db down"));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(invoiceRepository.findByBooking_Id(booking.getId())).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByInvoice_IdOrderByAttemptNo(invoice.getId())).thenReturn(List.of());

        job.process(NOW);

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.EXPIRED);
    }

    @Test
    void runUsesCurrentTime() {
        when(bookingRepository.findIdPaymentOverdue(any(), any(), any(), any())).thenReturn(List.of());

        job.run();

        verify(bookingRepository).findIdPaymentOverdue(eq(Booking.Status.AWAITING_PAYMENT), any(), any(), any());
    }

    private void candidate(List<Payment> history) {
        when(bookingRepository.findIdPaymentOverdue(any(), any(), any(), any())).thenReturn(List.of(booking.getId()));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(invoiceRepository.findByBooking_Id(booking.getId())).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByInvoice_IdOrderByAttemptNo(invoice.getId())).thenReturn(history);
    }

    private void assertUntouched() {
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        verify(bookingRepository, never()).save(any());
        verifyNoInteractions(publisher);
    }
}
