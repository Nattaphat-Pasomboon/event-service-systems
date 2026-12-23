package com.event.backend.modules.booking.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingPreferredBoothRepository;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.invoice.service.InvoiceService;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.approvedModeB;
import static com.event.backend.modules.booking.BookingFixture.boothOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BookingAllocationServiceTest {

    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final EventBoothRepository boothRepository = mock(EventBoothRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final InvoiceService invoiceService = mock(InvoiceService.class);
    private final BookingAllocationService service = new BookingAllocationService(bookingRepository,
            boothRepository, new BookingViewFactory(mock(VendorProfileRepository.class),
            mock(BookingPreferredBoothRepository.class), bookingRepository), invoiceService, publisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final Booking booking = approvedModeB(LocalDateTime.now());
    private final UUID organizerId = booking.getEvent().getOrganizer().getId();
    private final EventBooth booth = boothOf(booking, "B05");

    @Test
    void allocatesBoothAndTellsVendor() {
        stored();

        BookingView result = service.allocate(organizerId, booking.getId(), booth.getId());

        assertThat(booking.getBooth()).isSameAs(booth);
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        assertThat(result.boothCode()).isEqualTo("B05");
        assertThat(result.zoneId()).isEqualTo(booking.getZone().getId());
        verify(bookingRepository).saveAndFlush(booking);
        assertThat(booking.getAllocatedAt()).isNotNull();
        verify(invoiceService).autoIssue(eq(booking), any());
        verify(publisher).publishEvent(BookingNotice.of(BookingNotice.Type.ALLOCATED, booking));
    }

    @Test
    void lastDayOfEventStillAllowsAllocation() {
        stored();
        booking.getEvent().setEndDate(LocalDate.now());

        service.allocate(organizerId, booking.getId(), booth.getId());

        assertThat(booking.getBooth()).isSameAs(booth);
    }

    @Test
    void bookingOfSomeoneElseIsNotFound() {
        stored();

        assertFailure(() -> service.allocate(UUID.randomUUID(), booking.getId(), booth.getId()),
                HttpStatus.NOT_FOUND, "ไม่พบการจอง");
        assertNothingChanged();
        verifyNoInteractions(boothRepository);
    }

    @Test
    void onlyModeBEventCanBeAllocated() {
        stored();
        booking.getEvent().setBookingMode(Event.BookingMode.MODE_A);

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.CONFLICT, "Event นี้ไม่ใช่โหมด B จัดสรรบูธไม่ได้");
        assertNothingChanged();
    }

    @Test
    void bookingMustBeApprovedFirst() {
        stored();
        for (Booking.Status status : new Booking.Status[]{Booking.Status.PENDING_APPROVAL,
                Booking.Status.REJECTED, Booking.Status.CANCELLED}) {
            booking.setStatus(status);

            assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                    HttpStatus.CONFLICT, "จัดสรรบูธได้เฉพาะการจองที่อนุมัติแล้ว");
        }
        assertNothingChanged();
    }

    @Test
    void oneBoothPerBooking() {
        stored();
        booking.setBooth(boothOf(booking, "B01"));

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.CONFLICT, "การจองนี้จัดสรรบูธแล้ว");
        assertThat(booking.getBooth().getCode()).isEqualTo("B01");
        assertNothingChanged();
    }

    @Test
    void finishedEventTakesNoAllocation() {
        stored();
        booking.getEvent().setStatus(Event.Status.CANCELLED);

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว จัดสรรบูธไม่ได้");
        assertNothingChanged();
    }

    @Test
    void endedEventTakesNoAllocation() {
        stored();
        booking.getEvent().setEndDate(LocalDate.now().minusDays(1));

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.CONFLICT, "จัดสรรบูธไม่ได้ งานจบไปแล้ว");
        assertNothingChanged();
    }

    @Test
    void unknownBoothIsNotFound() {
        stored();

        assertFailure(() -> service.allocate(organizerId, booking.getId(), UUID.randomUUID()),
                HttpStatus.NOT_FOUND, "ไม่พบบูธ");
        assertNothingChanged();
    }

    @Test
    void boothOfAnotherEventIsNotFound() {
        stored();
        Event other = new Event();
        other.setId(UUID.randomUUID());
        booth.setEvent(other);

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.NOT_FOUND, "ไม่พบบูธ");
        assertNothingChanged();
    }

    @Test
    void boothMustBeInZoneVendorChose() {
        stored();
        EventZone other = new EventZone();
        other.setId(UUID.randomUUID());
        booth.setZone(other);

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.BAD_REQUEST, "บูธไม่อยู่ในโซนที่ผู้ค้าเลือก");

        booth.setZone(null);
        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.BAD_REQUEST, "บูธไม่อยู่ในโซนที่ผู้ค้าเลือก");
        assertNothingChanged();
    }

    @Test
    void disabledBoothCannotBeAllocated() {
        stored();
        booth.setStatus(EventBooth.Status.DISABLED);

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.CONFLICT, "บูธนี้ปิดใช้งานอยู่");
        assertNothingChanged();
    }

    @Test
    void boothHeldByAnotherBookingCannotBeAllocated() {
        stored();
        when(bookingRepository.existsByBooth_IdAndStatusIn(booth.getId(), Booking.OPEN_STATUS)).thenReturn(true);

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.CONFLICT, "บูธนี้มีการจองอื่นถืออยู่แล้ว");
        assertNothingChanged();
    }

    @Test
    void raceLostToAnotherBookingIsConflictToo() {
        stored();
        when(bookingRepository.saveAndFlush(booking))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uk_booking_open_booth'"));

        assertFailure(() -> service.allocate(organizerId, booking.getId(), booth.getId()),
                HttpStatus.CONFLICT, "บูธนี้มีการจองอื่นถืออยู่แล้ว");
        verifyNoInteractions(publisher, invoiceService);
    }

    private void stored() {
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(boothRepository.findById(booth.getId())).thenReturn(Optional.of(booth));
    }

    private void assertNothingChanged() {
        verify(bookingRepository, never()).saveAndFlush(any());
        verifyNoInteractions(invoiceService);
        verifyNoInteractions(publisher);
    }

    private static void assertFailure(ThrowingCallable action, HttpStatus status, String message) {
        assertThatThrownBy(action)
                .hasMessage(message)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status));
    }
}
