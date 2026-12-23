package com.event.backend.modules.checkin.service;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.repository.VendorPenaltyRepository;
import com.event.backend.modules.penalty.service.PenaltyService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
import static org.mockito.Mockito.when;

class NoShowJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 12, 0);

    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final VendorPenaltyRepository penaltyRepository = mock(VendorPenaltyRepository.class);
    private final AttendanceService attendanceService = mock(AttendanceService.class);
    private final PenaltyService penaltyService = mock(PenaltyService.class);
    private final NoShowJob job = new NoShowJob(bookingRepository, penaltyRepository, attendanceService,
            penaltyService, TransactionOperations.withoutTransaction(), 120, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final Booking booking = billable(NOW.minusDays(5));
    private final Event event = booking.getEvent();

    {
        booking.setStatus(Booking.Status.PAID);
        event.setStatus(Event.Status.OPEN);
        event.setStartDate(NOW.toLocalDate());
        event.setOpenTime(LocalTime.of(10, 0));
        when(bookingRepository.findIdNoShowCandidate(any(), any(), any())).thenReturn(List.of(booking.getId()));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(penaltyRepository.findByStatusAndBannedUntilLessThanEqual(any(), any())).thenReturn(List.of());
    }

    @Test
    void candidateQueryAsksForPaidBookingsOfStartedEvents() {
        job.process(NOW);

        verify(bookingRepository).findIdNoShowCandidate(Booking.Status.PAID,
                List.of(Event.Status.OPEN, Event.Status.CLOSED), NOW.toLocalDate());
    }

    @Test
    void marksNoShowOnceGraceHasPassed() {
        job.process(NOW);

        verify(attendanceService).apply(booking, Booking.Attendance.NO_SHOW, null, NOW);
    }

    @Test
    void waitsUntilTheGraceIsOver() {
        job.process(NOW.minusSeconds(1));

        verify(attendanceService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void gracePeriodComesFromConfiguration() {
        NoShowJob oneHour = new NoShowJob(bookingRepository, penaltyRepository, attendanceService, penaltyService,
                TransactionOperations.withoutTransaction(), 60, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

        oneHour.process(NOW.minusMinutes(60));

        verify(attendanceService).apply(booking, Booking.Attendance.NO_SHOW, null, NOW.minusMinutes(60));
    }

    @Test
    void bookingPaidAfterTheGraceIsNeverMarked() {
        when(bookingRepository.findPaidAt(booking.getId())).thenReturn(NOW.plusMinutes(1));

        job.process(NOW.plusMinutes(10));

        verify(attendanceService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void bookingPaidBeforeTheGraceIsMarked() {
        when(bookingRepository.findPaidAt(booking.getId())).thenReturn(NOW.minusMinutes(121));

        job.process(NOW);

        verify(attendanceService).apply(booking, Booking.Attendance.NO_SHOW, null, NOW);
    }

    @Test
    void eventWithoutOpenTimeIsSkipped() {
        event.setOpenTime(null);

        job.process(NOW);

        verify(attendanceService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void futureStartIsSkipped() {
        event.setStartDate(LocalDate.of(2026, 12, 15));
        event.setOpenTime(LocalTime.of(0, 0));

        job.process(NOW);

        verify(attendanceService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void alreadyDecidedBookingIsLeftAlone() {
        for (Booking.Attendance decided : Booking.Attendance.values()) {
            booking.setAttendanceStatus(decided);
            job.process(NOW);
        }

        verify(attendanceService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void bookingThatIsNoLongerPaidOrInClosedEventIsSkipped() {
        booking.setStatus(Booking.Status.CANCELLED);
        job.process(NOW);
        booking.setStatus(Booking.Status.PAID);
        event.setStatus(Event.Status.CANCELLED);
        job.process(NOW);

        verify(attendanceService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void vanishedBookingIsSkipped() {
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.empty());

        job.process(NOW);

        verify(attendanceService, never()).apply(any(), any(), any(), any());
    }

    @Test
    void oneFailureDoesNotStopTheOthers() {
        Booking second = billable(NOW.minusDays(5));
        second.setStatus(Booking.Status.PAID);
        second.getEvent().setStatus(Event.Status.OPEN);
        second.getEvent().setStartDate(NOW.toLocalDate());
        second.getEvent().setOpenTime(LocalTime.of(10, 0));
        when(bookingRepository.findIdNoShowCandidate(any(), any(), any()))
                .thenReturn(List.of(booking.getId(), second.getId()));
        when(bookingRepository.findByIdForUpdate(second.getId())).thenReturn(Optional.of(second));
        doThrow(new IllegalStateException("boom")).when(attendanceService)
                .apply(eq(booking), any(), any(), any());

        job.process(NOW);

        verify(attendanceService).apply(second, Booking.Attendance.NO_SHOW, null, NOW);
    }

    @Test
    void expiredBansAreReleasedAndOneFailureDoesNotStopOthers() {
        VendorPenalty first = new VendorPenalty(UUID.randomUUID(), NOW);
        VendorPenalty second = new VendorPenalty(UUID.randomUUID(), NOW);
        when(bookingRepository.findIdNoShowCandidate(any(), any(), any())).thenReturn(List.of());
        when(penaltyRepository.findByStatusAndBannedUntilLessThanEqual(VendorPenalty.Status.BANNED, NOW))
                .thenReturn(List.of(first, second));
        doThrow(new IllegalStateException("boom")).when(penaltyService).recompute(first.getVendorId(), NOW);

        job.process(NOW);

        verify(penaltyService).recompute(second.getVendorId(), NOW);
        assertThat(first.getVendorId()).isNotEqualTo(second.getVendorId());
    }
}
