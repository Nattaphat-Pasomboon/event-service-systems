package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.event.dto.EventStatusResult;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventLifecycleServiceTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final EventLifecycleService service = new EventLifecycleService(eventRepository, auditLogService,
            bookingRepository, paymentRepository, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final LocalDate today = LocalDate.now(BackendApplication.TIME_ZONE);
    private final UserAccount organizer = new UserAccount();
    private final Event event = new Event();

    @BeforeEach
    void givenOpenEvent() {
        organizer.setId(UUID.randomUUID());
        event.setId(UUID.randomUUID());
        event.setCode("EV-0001");
        event.setOrganizer(organizer);
        event.setStatus(Event.Status.OPEN);
        event.setStartDate(today.plusDays(5));
        event.setEndDate(today.plusDays(6));
        when(eventRepository.findByIdForUpdate(event.getId())).thenReturn(Optional.of(event));
    }

    @Test
    void organizerClosesAnOpenEventAndItIsAudited() {
        EventStatusResult result = service.close(organizer.getId(), event.getId());

        assertThat(result.status()).isEqualTo(Event.Status.CLOSED);
        assertThat(event.getStatus()).isEqualTo(Event.Status.CLOSED);
        verify(auditLogService).recordEventAction(eq(organizer), eq(event.getId()), eq("EV-0001"),
                eq(AuditLogService.EventAction.EVENT_CLOSE), contains("OPEN -> CLOSED"));
    }

    @Test
    void closingOutOfOrderIsConflict() {
        for (Event.Status status : new Event.Status[]{Event.Status.DRAFT, Event.Status.PENDING_APPROVAL,
                Event.Status.CLOSED, Event.Status.COMPLETED, Event.Status.CANCELLED}) {
            event.setStatus(status);
            assertThatThrownBy(() -> service.close(organizer.getId(), event.getId()))
                    .isInstanceOfSatisfying(BusinessException.class,
                            failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.CONFLICT));
            assertThat(event.getStatus()).isEqualTo(status);
        }
        verify(auditLogService, never()).recordEventAction(any(), any(), any(), any(), any());
    }

    @Test
    void completesAClosedEventOnceItHasStarted() {
        event.setStatus(Event.Status.CLOSED);
        event.setStartDate(today.minusDays(1));
        event.setEndDate(today);

        EventStatusResult result = service.complete(organizer.getId(), event.getId());

        assertThat(result.status()).isEqualTo(Event.Status.COMPLETED);
        verify(auditLogService).recordEventAction(eq(organizer), eq(event.getId()), eq("EV-0001"),
                eq(AuditLogService.EventAction.EVENT_COMPLETE), contains("CLOSED -> COMPLETED"));
    }

    @Test
    void cannotCompleteBeforeTheEventEndsOrOutOfOrder() {
        event.setStatus(Event.Status.CLOSED);
        assertThatThrownBy(() -> service.complete(organizer.getId(), event.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.CONFLICT));

        event.setEndDate(today.minusDays(1));
        for (Event.Status status : new Event.Status[]{Event.Status.DRAFT, Event.Status.PENDING_APPROVAL,
                Event.Status.OPEN, Event.Status.COMPLETED, Event.Status.CANCELLED}) {
            event.setStatus(status);
            assertThatThrownBy(() -> service.complete(organizer.getId(), event.getId()))
                    .isInstanceOfSatisfying(BusinessException.class,
                            failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        }
        verify(auditLogService, never()).recordEventAction(any(), any(), any(), any(), any());
    }

    @Test
    void anotherOrganizerGetsNotFound() {
        assertThatThrownBy(() -> service.close(UUID.randomUUID(), event.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(event.getStatus()).isEqualTo(Event.Status.OPEN);
    }

    @Test
    void autoCloseWaitsForTheStartDateAndSkipsAlreadyChangedEvents() {
        assertThat(service.autoClose(event.getId(), today)).isFalse();
        assertThat(event.getStatus()).isEqualTo(Event.Status.OPEN);

        assertThat(service.autoClose(event.getId(), today.plusDays(5))).isTrue();
        assertThat(event.getStatus()).isEqualTo(Event.Status.CLOSED);
        verify(auditLogService).recordEventAction(eq(organizer), eq(event.getId()), eq("EV-0001"),
                eq(AuditLogService.EventAction.EVENT_CLOSE), contains("ระบบเปลี่ยนอัตโนมัติ"));

        // ผู้จัดงานปิดไปแล้ว job ที่มาทีหลังต้องไม่ทำซ้ำ
        assertThat(service.autoClose(event.getId(), today.plusDays(5))).isFalse();
        assertThat(service.autoClose(UUID.randomUUID(), today)).isFalse();
    }

    @Test
    void aSlipWaitingForReviewBlocksCompletionAndTheJobRetriesLater() {
        event.setStatus(Event.Status.CLOSED);
        event.setStartDate(today.minusDays(3));
        event.setEndDate(today.minusDays(2));
        Booking booking = booking(Booking.Status.AWAITING_PAYMENT);
        Payment slip = payment(booking, Payment.Status.PENDING);
        when(bookingRepository.findByEventForUpdate(event.getId(), Booking.OPEN_STATUS)).thenReturn(List.of(booking));
        when(paymentRepository.findByBookingIdIn(List.of(booking.getId()))).thenReturn(List.of(slip));

        assertThatThrownBy(() -> service.complete(organizer.getId(), event.getId()))
                .isInstanceOfSatisfying(BusinessException.class, failure -> {
                    assertThat(failure.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(failure.getMessage()).contains("สลิป");
                });
        assertThat(service.autoComplete(event.getId(), today)).isFalse();
        assertThat(event.getStatus()).isEqualTo(Event.Status.CLOSED);
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);

        slip.setStatus(Payment.Status.CONFIRMED);
        assertThat(service.autoComplete(event.getId(), today)).isTrue();
        assertThat(event.getStatus()).isEqualTo(Event.Status.COMPLETED);
    }

    @Test
    void completionReleasesBookingsWithoutVerifiedMoneyButNeverOnesAlreadyPartlyPaid() {
        event.setStatus(Event.Status.CLOSED);
        event.setStartDate(today.minusDays(3));
        event.setEndDate(today.minusDays(2));
        Booking unreviewed = booking(Booking.Status.PENDING_APPROVAL);
        Booking unpaid = booking(Booking.Status.AWAITING_PAYMENT);
        Booking rejectedOnly = booking(Booking.Status.AWAITING_PAYMENT);
        Booking partlyPaid = booking(Booking.Status.AWAITING_PAYMENT);
        Booking paid = booking(Booking.Status.PAID);
        when(bookingRepository.findByEventForUpdate(event.getId(), Booking.OPEN_STATUS))
                .thenReturn(List.of(unreviewed, unpaid, rejectedOnly, partlyPaid, paid));
        when(paymentRepository.findByBookingIdIn(any())).thenReturn(List.of(
                payment(rejectedOnly, Payment.Status.REJECTED),
                payment(partlyPaid, Payment.Status.CONFIRMED, "500.00"),
                payment(paid, Payment.Status.CONFIRMED, "1500.00")));

        service.complete(organizer.getId(), event.getId());

        assertThat(unreviewed.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(unreviewed.getReason()).isEqualTo(EventLifecycleService.LEFTOVER_REASON);
        assertThat(unpaid.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(rejectedOnly.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(partlyPaid.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        assertThat(paid.getStatus()).isEqualTo(Booking.Status.PAID);
        verify(auditLogService).recordEventAction(eq(organizer), eq(event.getId()), eq("EV-0001"),
                eq(AuditLogService.EventAction.EVENT_COMPLETE), contains("ยกเลิกการจองที่ค้าง 3 รายการ"));
    }

    private Booking booking(Booking.Status status) {
        Booking booking = new Booking();
        booking.setId(UUID.randomUUID());
        booking.setEvent(event);
        booking.setStatus(status);
        return booking;
    }

    private Payment payment(Booking booking, Payment.Status status) {
        return payment(booking, status, null);
    }

    private Payment payment(Booking booking, Payment.Status status, String verified) {
        Invoice invoice = new Invoice();
        invoice.setBooking(booking);
        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setStatus(status);
        payment.setVerifiedAmount(verified == null ? null : new java.math.BigDecimal(verified));
        return payment;
    }

    @Test
    void autoCompleteNeedsTheEndDateToHavePassed() {
        event.setStatus(Event.Status.CLOSED);

        assertThat(service.autoComplete(event.getId(), today.plusDays(6))).isFalse();
        assertThat(service.autoComplete(event.getId(), today.plusDays(7))).isTrue();
        assertThat(event.getStatus()).isEqualTo(Event.Status.COMPLETED);
        assertThat(service.autoComplete(event.getId(), today.plusDays(8))).isFalse();
    }
}
