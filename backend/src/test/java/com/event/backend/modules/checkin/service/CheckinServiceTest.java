package com.event.backend.modules.checkin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.checkin.dto.Attendance;
import com.event.backend.modules.checkin.dto.CheckinRequest;
import com.event.backend.modules.checkin.dto.CheckinResult;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.penalty.service.PenaltyService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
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

class CheckinServiceTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final PenaltyService penaltyService = mock(PenaltyService.class);
    private final AttendanceService attendanceService = new AttendanceService(eventRepository, bookingRepository,
            userAccountRepository, penaltyService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));
    private final CheckinService service = new CheckinService(eventRepository, bookingRepository, attendanceService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final LocalDate today = LocalDate.now(BackendApplication.TIME_ZONE);
    private final Booking booking = billable(LocalDateTime.now(BackendApplication.TIME_ZONE).minusDays(3));
    private final Event event = booking.getEvent();
    private final UserAccount organizer = event.getOrganizer();
    private final UUID organizerId = organizer.getId();
    private final String token = CheckinToken.generate();

    {
        event.setStartDate(today);
        event.setEndDate(today.plusDays(1));
        booking.setStatus(Booking.Status.PAID);
        booking.setCheckinTokenHash(CheckinToken.hash(token));
        when(eventRepository.findById(event.getId())).thenReturn(Optional.of(event));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(bookingRepository.findIdByCheckinTokenHash(CheckinToken.hash(token), event.getId()))
                .thenReturn(Optional.of(booking.getId()));
        when(userAccountRepository.getReferenceById(organizerId)).thenReturn(organizer);
        when(bookingRepository.countByEvent_IdAndStatus(event.getId(), Booking.Status.PAID)).thenReturn(5);
        when(bookingRepository.countByEvent_IdAndStatusAndCheckedInAtIsNotNull(event.getId(), Booking.Status.PAID))
                .thenReturn(2);
    }

    @Test
    void scanningQrChecksVendorInAndReturnsCounts() {
        CheckinResult result = service.checkIn(organizerId, event.getId(), new CheckinRequest(token, null));

        assertThat(booking.getCheckedInAt()).isNotNull();
        assertThat(booking.getCheckedInBy()).isSameAs(organizer);
        assertThat(booking.getAttendanceStatus()).isEqualTo(Booking.Attendance.ATTENDED);
        assertThat(result.item().status()).isEqualTo(Booking.Attendance.ATTENDED);
        assertThat(result.item().bookingId()).isEqualTo(booking.getId());
        assertThat(result.item().checkedIn()).isTrue();
        assertThat(result.item().boothCode()).isEqualTo("A05");
        assertThat(result.item().vendorName()).isEqualTo("ผู้ค้า");
        assertThat(result.checkedIn()).isEqualTo(2);
        assertThat(result.total()).isEqualTo(5);
        verify(bookingRepository).saveAndFlush(booking);
    }

    @Test
    void tickingNameInListWorksWithBookingId() {
        service.checkIn(organizerId, event.getId(), new CheckinRequest(null, booking.getId()));

        assertThat(booking.getCheckedInAt()).isNotNull();
        verify(bookingRepository, never()).findIdByCheckinTokenHash(any(), any());
    }

    @Test
    void tokenIsTrimmedBeforeLookup() {
        service.checkIn(organizerId, event.getId(), new CheckinRequest("  " + token + "\n", null));

        assertThat(booking.getCheckedInAt()).isNotNull();
    }

    @Test
    void needsExactlyOneOfTokenAndBookingId() {
        for (CheckinRequest bad : new CheckinRequest[]{new CheckinRequest(null, null), new CheckinRequest("", null),
                new CheckinRequest("  ", null), new CheckinRequest(token, booking.getId())}) {
            assertThatThrownBy(() -> service.checkIn(organizerId, event.getId(), bad))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("อย่างใดอย่างหนึ่ง");
        }
        verify(bookingRepository, never()).saveAndFlush(any());
    }

    @Test
    void unknownTokenIsNotFound() {
        assertNotFound(new CheckinRequest("nope", null), "ไม่พบการจองจาก QR");
    }

    @Test
    void tokenOfAnotherEventIsNotFound() {
        when(bookingRepository.findIdByCheckinTokenHash(CheckinToken.hash(token), event.getId()))
                .thenReturn(Optional.empty());

        assertNotFound(new CheckinRequest(token, null), "ไม่พบการจองจาก QR");
    }

    @Test
    void bookingOfAnotherEventIsNotFound() {
        Booking other = billable(LocalDateTime.now(BackendApplication.TIME_ZONE));
        other.setStatus(Booking.Status.PAID);
        when(bookingRepository.findByIdForUpdate(other.getId())).thenReturn(Optional.of(other));

        assertNotFound(new CheckinRequest(null, other.getId()), "ไม่พบการจอง");
        assertThat(other.getCheckedInAt()).isNull();
    }

    @Test
    void unknownBookingIsNotFound() {
        assertNotFound(new CheckinRequest(null, UUID.randomUUID()), "ไม่พบการจอง");
    }

    @Test
    void organizerOfAnotherEventSeesNothing() {
        assertThatThrownBy(() -> service.checkIn(UUID.randomUUID(), event.getId(), new CheckinRequest(token, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.attendance(UUID.randomUUID(), event.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(booking.getCheckedInAt()).isNull();
    }

    @Test
    void unknownEventIsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(eventRepository.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.checkIn(organizerId, unknown, new CheckinRequest(token, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void unpaidBookingCannotCheckIn() {
        for (Booking.Status status : List.of(Booking.Status.PENDING_APPROVAL, Booking.Status.AWAITING_PAYMENT,
                Booking.Status.REJECTED, Booking.Status.CANCELLED)) {
            booking.setStatus(status);
            assertConflict(new CheckinRequest(token, null), "ยังไม่ได้ชำระเงิน");
        }
        assertThat(booking.getCheckedInAt()).isNull();
    }

    @Test
    void secondCheckInIsConflictAndKeepsFirstTime() {
        LocalDateTime first = LocalDateTime.now(BackendApplication.TIME_ZONE).minusHours(1);
        booking.setCheckedInAt(first);

        assertConflict(new CheckinRequest(token, null), "เช็คอินแล้ว");
        assertThat(booking.getCheckedInAt()).isEqualTo(first);
        verify(bookingRepository, never()).saveAndFlush(any());
    }

    @Test
    void onlyOpenOrClosedEventCanCheckIn() {
        for (Event.Status status : List.of(Event.Status.DRAFT, Event.Status.PENDING_APPROVAL,
                Event.Status.COMPLETED, Event.Status.CANCELLED)) {
            event.setStatus(status);
            assertConflict(new CheckinRequest(token, null), "ไม่ได้เปิดอยู่");
        }
        event.setStatus(Event.Status.CLOSED);
        service.checkIn(organizerId, event.getId(), new CheckinRequest(token, null));
        assertThat(booking.getCheckedInAt()).isNotNull();
    }

    @Test
    void onlyOnTheDaysOfTheEvent() {
        event.setStartDate(today.plusDays(1));
        event.setEndDate(today.plusDays(2));
        assertConflict(new CheckinRequest(token, null), "เฉพาะวันที่จัดงาน");
        event.setStartDate(today.minusDays(3));
        event.setEndDate(today.minusDays(1));
        assertConflict(new CheckinRequest(token, null), "เฉพาะวันที่จัดงาน");
        assertThat(booking.getCheckedInAt()).isNull();
    }

    @Test
    void firstAndLastDayOfEventAreIncluded() {
        event.setStartDate(today.minusDays(2));
        event.setEndDate(today);
        service.checkIn(organizerId, event.getId(), new CheckinRequest(token, null));
        assertThat(booking.getCheckedInAt()).isNotNull();

        booking.setCheckedInAt(null);
        event.setStartDate(today);
        event.setEndDate(today);
        service.checkIn(organizerId, event.getId(), new CheckinRequest(token, null));
        assertThat(booking.getCheckedInAt()).isNotNull();
    }

    @Test
    void eventWithoutDatesCannotCheckIn() {
        event.setStartDate(null);
        assertConflict(new CheckinRequest(token, null), "ยังไม่ได้กำหนดวันจัดงาน");
        event.setStartDate(today);
        event.setEndDate(null);
        assertConflict(new CheckinRequest(token, null), "ยังไม่ได้กำหนดวันจัดงาน");
    }

    @Test
    void attendanceCountsCheckedInOverTotal() {
        Booking second = billable(LocalDateTime.now(BackendApplication.TIME_ZONE).minusDays(2));
        second.setStatus(Booking.Status.PAID);
        second.setCheckedInAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        when(bookingRepository.findAttendance(event.getId(), Booking.Status.PAID))
                .thenReturn(List.of(booking, second));

        Attendance result = service.attendance(organizerId, event.getId());

        assertThat(result.total()).isEqualTo(2);
        assertThat(result.checkedIn()).isEqualTo(1);
        assertThat(result.itemList()).extracting(item -> item.checkedIn()).containsExactly(false, true);
        assertThat(result.itemList().get(1).checkedInAt()).isEqualTo(second.getCheckedInAt());
    }

    @Test
    void attendanceOfEventWithoutPaidBookingIsZeroOverZero() {
        when(bookingRepository.findAttendance(eq(event.getId()), any())).thenReturn(List.of());

        Attendance result = service.attendance(organizerId, event.getId());

        assertThat(result.checkedIn()).isZero();
        assertThat(result.total()).isZero();
        assertThat(result.itemList()).isEmpty();
    }

    @Test
    void attendanceIsViewableOutsideEventDays() {
        event.setStatus(Event.Status.COMPLETED);
        event.setStartDate(today.minusDays(9));
        event.setEndDate(today.minusDays(8));
        when(bookingRepository.findAttendance(event.getId(), Booking.Status.PAID)).thenReturn(List.of(booking));

        assertThat(service.attendance(organizerId, event.getId()).total()).isEqualTo(1);
    }

    private void assertNotFound(CheckinRequest form, String message) {
        assertThatThrownBy(() -> service.checkIn(organizerId, event.getId(), form))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(error.getMessage()).contains(message);
                });
    }

    private void assertConflict(CheckinRequest form, String message) {
        assertThatThrownBy(() -> service.checkIn(organizerId, event.getId(), form))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.getMessage()).contains(message);
                });
    }
}
