package com.event.backend.modules.checkin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.checkin.dto.AttendanceItem;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.penalty.service.PenaltyService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AttendanceServiceTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final PenaltyService penaltyService = mock(PenaltyService.class);
    private final AttendanceService service = new AttendanceService(eventRepository, bookingRepository,
            userAccountRepository, penaltyService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final LocalDate today = LocalDate.now(BackendApplication.TIME_ZONE);
    private final Booking booking = billable(LocalDateTime.now(BackendApplication.TIME_ZONE).minusDays(3));
    private final Event event = booking.getEvent();
    private final UserAccount organizer = event.getOrganizer();
    private final UUID organizerId = organizer.getId();
    private final UUID vendorId = booking.getVendor().getId();

    {
        event.setStatus(Event.Status.OPEN);
        event.setStartDate(today);
        event.setEndDate(today.plusDays(1));
        booking.setStatus(Booking.Status.PAID);
        when(eventRepository.findById(event.getId())).thenReturn(Optional.of(event));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(userAccountRepository.getReferenceById(organizerId)).thenReturn(organizer);
    }

    @Test
    void markingNoShowStampsTimeClearsCheckInAndRecomputesPenalty() {
        booking.setCheckedInAt(LocalDateTime.now());
        booking.setCheckedInBy(organizer);
        booking.setAttendanceStatus(Booking.Attendance.ATTENDED);

        AttendanceItem item = service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.NO_SHOW);

        assertThat(booking.getAttendanceStatus()).isEqualTo(Booking.Attendance.NO_SHOW);
        assertThat(booking.getNoShowAt()).isNotNull();
        assertThat(booking.getCheckedInAt()).isNull();
        assertThat(booking.getCheckedInBy()).isNull();
        assertThat(item.status()).isEqualTo(Booking.Attendance.NO_SHOW);
        assertThat(item.checkedIn()).isFalse();
        verify(bookingRepository).saveAndFlush(booking);
        verify(penaltyService).recompute(any(UUID.class), any(LocalDateTime.class));
    }

    @Test
    void changingNoShowBackToExcusedClearsStampAndRecomputes() {
        booking.setAttendanceStatus(Booking.Attendance.NO_SHOW);
        booking.setNoShowAt(LocalDateTime.now().minusHours(1));

        service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.EXCUSED);

        assertThat(booking.getAttendanceStatus()).isEqualTo(Booking.Attendance.EXCUSED);
        assertThat(booking.getNoShowAt()).isNull();
        verify(penaltyService).recompute(eq(vendorId), any(LocalDateTime.class));
    }

    @Test
    void changingNoShowToAttendedChecksVendorInAndRecomputes() {
        booking.setAttendanceStatus(Booking.Attendance.NO_SHOW);
        booking.setNoShowAt(LocalDateTime.now().minusHours(1));

        service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.ATTENDED);

        assertThat(booking.getNoShowAt()).isNull();
        assertThat(booking.getCheckedInAt()).isNotNull();
        assertThat(booking.getCheckedInBy()).isSameAs(organizer);
        verify(penaltyService).recompute(eq(vendorId), any(LocalDateTime.class));
    }

    @Test
    void movingBetweenNonNoShowStatusesDoesNotTouchPenalty() {
        service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.EXCUSED);
        service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.ATTENDED);

        verify(penaltyService, never()).recompute(any(), any());
    }

    @Test
    void sameStatusAgainIsConflict() {
        booking.setAttendanceStatus(Booking.Attendance.EXCUSED);

        assertConflict(() -> service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.EXCUSED));
        verify(bookingRepository, never()).saveAndFlush(any());
    }

    @Test
    void noShowBeforeEventStartsIsConflict() {
        event.setStartDate(today.plusDays(1));

        assertConflict(() -> service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.NO_SHOW));
        assertThat(booking.getAttendanceStatus()).isNull();
        verify(penaltyService, never()).recompute(any(), any());
    }

    @Test
    void excusedBeforeEventStartsIsAllowed() {
        event.setStartDate(today.plusDays(1));

        service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.EXCUSED);

        assertThat(booking.getAttendanceStatus()).isEqualTo(Booking.Attendance.EXCUSED);
    }

    @Test
    void onlyPaidBookingCanBeMarked() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);

        assertConflict(() -> service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.NO_SHOW));
    }

    @Test
    void eventMustBeOpenClosedOrCompleted() {
        for (Event.Status status : new Event.Status[]{Event.Status.DRAFT, Event.Status.PENDING_APPROVAL,
                Event.Status.CANCELLED}) {
            event.setStatus(status);
            assertConflict(() -> service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.EXCUSED));
        }
        for (Event.Status status : new Event.Status[]{Event.Status.OPEN, Event.Status.CLOSED,
                Event.Status.COMPLETED}) {
            event.setStatus(status);
            booking.setAttendanceStatus(null);
            service.mark(organizerId, event.getId(), booking.getId(), Booking.Attendance.EXCUSED);
        }
    }

    @Test
    void otherOrganizerGetsNotFound() {
        assertNotFound(() -> service.mark(UUID.randomUUID(), event.getId(), booking.getId(),
                Booking.Attendance.EXCUSED));
        verify(bookingRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void bookingOfAnotherEventIsNotFound() {
        UUID otherEvent = UUID.randomUUID();
        Event other = new Event();
        other.setId(otherEvent);
        other.setOrganizer(organizer);
        other.setStatus(Event.Status.OPEN);
        other.setStartDate(today);
        when(eventRepository.findById(otherEvent)).thenReturn(Optional.of(other));

        assertNotFound(() -> service.mark(organizerId, otherEvent, booking.getId(), Booking.Attendance.EXCUSED));
        assertThat(booking.getAttendanceStatus()).isNull();
    }

    @Test
    void unknownBookingIsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(bookingRepository.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

        assertNotFound(() -> service.mark(organizerId, event.getId(), unknown, Booking.Attendance.EXCUSED));
    }


    private static void assertConflict(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    private static void assertNotFound(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
