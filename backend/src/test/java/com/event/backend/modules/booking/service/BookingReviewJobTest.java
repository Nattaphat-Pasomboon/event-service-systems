package com.event.backend.modules.booking.service;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.MailSendException;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.pending;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 2026-12-07 เป็นวันจันทร์ คำขอที่ส่งวันนั้นครบกำหนดวันพุธ 10:00 */
class BookingReviewJobTest {

    private static final LocalDateTime SUBMITTED = LocalDateTime.of(2026, 12, 7, 10, 0);
    private static final LocalDateTime DUE = LocalDateTime.of(2026, 12, 9, 10, 0);
    private static final LocalDateTime FIRST_FAILURE = LocalDateTime.of(2026, 12, 10, 10, 0);

    private final BookingRepository repository = mock(BookingRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final BookingMailer mailer = mock(BookingMailer.class);
    private final BookingReviewJob job =
            new BookingReviewJob(repository, TransactionOperations.withoutTransaction(), publisher, mailer, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    @Test
    void overdueBookingIsRemindedButStaysPending() {
        Booking booking = pending(SUBMITTED);
        LocalDateTime now = DUE.plusMinutes(1);
        candidate(now, booking);

        job.review(now);

        assertThat(booking.getRemindedAt()).isEqualTo(now);
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PENDING_APPROVAL);
        verify(repository).save(booking);
        verify(mailer).send(BookingNotice.of(BookingNotice.Type.REVIEW_OVERDUE, booking));
        verifyNoInteractions(publisher);
    }

    @Test
    void failedWarningIsNotRecordedAsSent() {
        Booking booking = pending(SUBMITTED);
        LocalDateTime now = DUE.plusMinutes(1);
        candidate(now, booking);
        failWarning();

        job.review(now);

        assertThat(booking.getRemindedAt()).isNull();
        assertThat(booking.getWarningFailedAt()).isEqualTo(now);
        verify(repository).save(booking);
    }

    @Test
    void firstFailureLongAfterDueIsStillRetried() {
        Booking booking = pending(SUBMITTED);
        LocalDateTime now = DUE.plusDays(30);
        candidate(now, booking);
        failWarning();

        job.review(now);

        assertThat(booking.getRemindedAt()).isNull();
        assertThat(booking.getWarningFailedAt()).isEqualTo(now);
    }

    @Test
    void warningStillRetriedAtEndOfRetryWindow() {
        Booking booking = pending(SUBMITTED);
        booking.setWarningFailedAt(FIRST_FAILURE);
        // 3 วันทำการหลังพลาดครั้งแรกวันพฤหัส คือวันอังคารถัดไป
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 10, 0);
        candidate(now, booking);
        failWarning();

        job.review(now);

        assertThat(booking.getRemindedAt()).isNull();
        assertThat(booking.getWarningFailedAt()).isEqualTo(FIRST_FAILURE);
    }

    @Test
    void unsendableWarningStartsGraceAfterRetryWindow() {
        Booking booking = pending(SUBMITTED);
        booking.setWarningFailedAt(FIRST_FAILURE);
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 10, 1);
        candidate(now, booking);
        failWarning();

        job.review(now);

        assertThat(booking.getRemindedAt()).isEqualTo(now);
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PENDING_APPROVAL);
        verify(repository).save(booking);
    }

    @Test
    void bookingStillInTimeIsLeftAlone() {
        Booking booking = pending(SUBMITTED);
        candidate(DUE, booking);

        job.review(DUE);

        assertUntouched(booking);
    }

    @Test
    void remindedBookingIsCancelledAfterGraceDay() {
        Booking booking = pending(SUBMITTED);
        booking.setRemindedAt(DUE.plusMinutes(10));
        LocalDateTime now = DUE.plusDays(1).plusMinutes(11);
        candidate(now, booking);

        job.review(now);

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(booking.getDecidedAt()).isEqualTo(now);
        assertThat(booking.getReason()).isEqualTo("ผู้จัดงานไม่พิจารณาภายในกำหนด");
        verify(repository).save(booking);
        verify(publisher).publishEvent(BookingNotice.of(BookingNotice.Type.AUTO_CANCELLED, booking));
    }

    @Test
    void remindedBookingKeepsItsGraceDay() {
        Booking booking = pending(SUBMITTED);
        booking.setRemindedAt(DUE.plusMinutes(10));
        LocalDateTime now = DUE.plusDays(1).plusMinutes(10);
        candidate(now, booking);

        job.review(now);

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PENDING_APPROVAL);
        verify(repository, never()).save(any());
        verifyNoInteractions(publisher);
    }

    @Test
    void bookingDecidedWhileWaitingForLockIsLeftAlone() {
        Booking booking = pending(SUBMITTED);
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        candidate(DUE.plusDays(1), booking);

        job.review(DUE.plusDays(1));

        verify(repository, never()).save(any());
        verifyNoInteractions(publisher);
    }

    @Test
    void bookingOfCancelledEventIsLeftAlone() {
        Booking booking = pending(SUBMITTED);
        booking.getEvent().setStatus(Event.Status.CANCELLED);
        candidate(DUE.plusDays(1), booking);

        job.review(DUE.plusDays(1));

        assertUntouched(booking);
    }

    @Test
    void failureOfOneBookingDoesNotStopTheNext() {
        Booking broken = pending(SUBMITTED);
        Booking healthy = pending(SUBMITTED);
        LocalDateTime now = DUE.plusMinutes(1);
        candidate(now, broken, healthy);
        when(repository.findByIdForUpdate(broken.getId())).thenThrow(new IllegalStateException("lock timeout"));

        job.review(now);

        assertThat(healthy.getRemindedAt()).isEqualTo(now);
    }

    private void assertUntouched(Booking booking) {
        assertThat(booking.getRemindedAt()).isNull();
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PENDING_APPROVAL);
        verify(repository, never()).save(any());
        verifyNoInteractions(publisher, mailer);
    }

    private void failWarning() {
        doThrow(new MailSendException("mailbox rejected")).when(mailer).send(any());
    }

    private void candidate(LocalDateTime now, Booking... booking) {
        List<UUID> id = Arrays.stream(booking).map(Booking::getId).toList();
        when(repository.findIdByStatus(Booking.Status.PENDING_APPROVAL, now.minusDays(2),
                List.of(Event.Status.OPEN, Event.Status.CLOSED))).thenReturn(id);
        for (Booking each : booking) {
            when(repository.findByIdForUpdate(each.getId())).thenReturn(Optional.of(each));
        }
    }
}
