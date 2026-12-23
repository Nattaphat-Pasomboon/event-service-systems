package com.event.backend.modules.invoice.service;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 2026-12-07 เป็นวันจันทร์ อนุมัติวันนั้นต้องออกใบแจ้งหนี้ภายในวันพฤหัส 10:00 */
class InvoiceOverdueJobTest {

    private static final LocalDateTime APPROVED = LocalDateTime.of(2026, 12, 7, 10, 0);
    private static final LocalDateTime DUE = LocalDateTime.of(2026, 12, 10, 10, 0);

    private final BookingRepository repository = mock(BookingRepository.class);
    private final InvoiceRepository invoiceRepository = mock(InvoiceRepository.class);
    private final InvoiceService invoiceService = mock(InvoiceService.class);
    private final InvoiceMailer mailer = mock(InvoiceMailer.class);
    private final InvoiceOverdueJob job = new InvoiceOverdueJob(repository, invoiceRepository, invoiceService,
            mailer, TransactionOperations.withoutTransaction(), java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    @Test
    void overdueBookingIsRemindedButNotIssuedYet() {
        Booking booking = billable(APPROVED);
        LocalDateTime now = DUE.plusMinutes(1);
        candidate(now, booking);

        job.process(now);

        assertThat(booking.getInvoiceRemindedAt()).isEqualTo(now);
        verify(repository).save(booking);
        verify(mailer).send(InvoiceNotice.overdue(booking));
        verify(invoiceService, never()).issueOverdue(any(), any());
    }

    @Test
    void candidateQueryLooksAtBookingsOldEnoughToBeOverdue() {
        LocalDateTime now = DUE.plusMinutes(1);
        when(repository.findIdInvoiceOverdue(any(), any(), any())).thenReturn(List.of());

        job.process(now);

        verify(repository).findIdInvoiceOverdue(Booking.Status.AWAITING_PAYMENT,
                List.of(Event.Status.OPEN, Event.Status.CLOSED), now.minusDays(3));
    }

    @Test
    void bookingOfEventSwitchedToAutoAfterApprovalIsStillIssued() {
        Booking booking = billable(APPROVED);
        booking.getEvent().setInvoiceMode(Event.InvoiceMode.AUTO);
        booking.setInvoiceRemindedAt(DUE.plusMinutes(10));
        LocalDateTime now = DUE.plusDays(2);
        candidate(now, booking);

        job.process(now);

        verify(invoiceService).issueOverdue(booking, now);
    }

    @Test
    void bookingOfEventSwitchedToAutoAfterApprovalIsRemindedFirst() {
        Booking booking = billable(APPROVED);
        booking.getEvent().setInvoiceMode(Event.InvoiceMode.AUTO);
        LocalDateTime now = DUE.plusMinutes(1);
        candidate(now, booking);

        job.process(now);

        assertThat(booking.getInvoiceRemindedAt()).isEqualTo(now);
        verify(mailer).send(InvoiceNotice.overdue(booking));
    }

    @Test
    void failedWarningIsNotRecordedAsSent() {
        Booking booking = billable(APPROVED);
        LocalDateTime now = DUE.plusMinutes(1);
        candidate(now, booking);
        failWarning();

        job.process(now);

        assertThat(booking.getInvoiceRemindedAt()).isNull();
        assertThat(booking.getInvoiceWarningFailedAt()).isEqualTo(now);
        verify(repository).save(booking);
        verify(invoiceService, never()).issueOverdue(any(), any());
    }

    @Test
    void warningStillRetriedAtEndOfRetryWindow() {
        Booking booking = billable(APPROVED);
        booking.setInvoiceWarningFailedAt(DUE);
        // 3 วันทำการหลังพลาดครั้งแรกวันพฤหัส คือวันอังคารถัดไป
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 10, 0);
        candidate(now, booking);
        failWarning();

        job.process(now);

        assertThat(booking.getInvoiceRemindedAt()).isNull();
        assertThat(booking.getInvoiceWarningFailedAt()).isEqualTo(DUE);
    }

    @Test
    void unsendableWarningStartsGraceAfterRetryWindow() {
        Booking booking = billable(APPROVED);
        booking.setInvoiceWarningFailedAt(DUE);
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 10, 1);
        candidate(now, booking);
        failWarning();

        job.process(now);

        assertThat(booking.getInvoiceRemindedAt()).isEqualTo(now);
        verify(invoiceService, never()).issueOverdue(any(), any());
    }

    @Test
    void bookingStillInTimeIsLeftAlone() {
        Booking booking = billable(APPROVED);
        candidate(DUE, booking);

        job.process(DUE);

        assertUntouched(booking);
    }

    @Test
    void remindedBookingIsIssuedAfterGraceDay() {
        Booking booking = billable(APPROVED);
        booking.setInvoiceRemindedAt(DUE.plusMinutes(10));
        LocalDateTime now = DUE.plusDays(1).plusMinutes(11);
        candidate(now, booking);

        job.process(now);

        verify(invoiceService).issueOverdue(booking, now);
        verifyNoInteractions(mailer);
    }

    @Test
    void remindedBookingKeepsItsGraceDay() {
        Booking booking = billable(APPROVED);
        booking.setInvoiceRemindedAt(DUE.plusMinutes(10));
        LocalDateTime now = DUE.plusDays(1).plusMinutes(10);
        candidate(now, booking);

        job.process(now);

        assertUntouched(booking);
    }

    @Test
    void organizerWhoIssuedMeanwhileIsNotIssuedAgain() {
        Booking booking = billable(APPROVED);
        booking.setInvoiceRemindedAt(DUE.plusMinutes(10));
        LocalDateTime now = DUE.plusDays(2);
        candidate(now, booking);
        when(invoiceRepository.existsByBooking_Id(booking.getId())).thenReturn(true);

        job.process(now);

        assertUntouched(booking);
    }

    @Test
    void bookingThatChangedWhileWaitingForLockIsSkipped() {
        for (int change = 0; change < 5; change++) {
            Booking booking = billable(APPROVED);
            booking.setInvoiceRemindedAt(DUE.plusMinutes(10));
            switch (change) {
                case 0 -> booking.setStatus(Booking.Status.CANCELLED);
                case 1 -> booking.setBooth(null);
                case 2 -> booking.getEvent().setStatus(Event.Status.COMPLETED);
                case 3 -> booking.getEvent().setEndDate(DUE.plusDays(2).toLocalDate().minusDays(1));
                default -> booking.getEvent().setStatus(Event.Status.CANCELLED);
            }
            LocalDateTime now = DUE.plusDays(2);
            candidate(now, booking);

            job.process(now);

            assertUntouched(booking);
        }
    }

    @Test
    void missingBookingIsSkipped() {
        LocalDateTime now = DUE.plusDays(2);
        UUID id = UUID.randomUUID();
        when(repository.findIdInvoiceOverdue(any(), any(), any())).thenReturn(List.of(id));
        when(repository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        job.process(now);

        verifyNoInteractions(invoiceService, mailer);
    }

    @Test
    void oneFailingBookingDoesNotStopTheOthers() {
        Booking broken = billable(APPROVED);
        Booking healthy = billable(APPROVED);
        healthy.setInvoiceRemindedAt(DUE.plusMinutes(10));
        LocalDateTime now = DUE.plusDays(2);
        when(repository.findIdInvoiceOverdue(any(), any(), any()))
                .thenReturn(List.of(broken.getId(), healthy.getId()));
        when(repository.findByIdForUpdate(broken.getId())).thenThrow(new IllegalStateException("db down"));
        when(repository.findByIdForUpdate(healthy.getId())).thenReturn(Optional.of(healthy));

        job.process(now);

        verify(invoiceService).issueOverdue(healthy, now);
    }

    private void candidate(LocalDateTime now, Booking booking) {
        when(repository.findIdInvoiceOverdue(eq(Booking.Status.AWAITING_PAYMENT), any(), eq(now.minusDays(3))))
                .thenReturn(List.of(booking.getId()));
        when(repository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
    }

    private void failWarning() {
        doThrow(new MailSendException("smtp down")).when(mailer).send(any());
    }

    private void assertUntouched(Booking booking) {
        verify(repository, never()).save(booking);
        verify(invoiceService, never()).issueOverdue(any(), any());
        verifyNoInteractions(mailer);
    }
}
