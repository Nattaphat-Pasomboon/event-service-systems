package com.event.backend.modules.invoice.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.dto.InvoiceView;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.entity.OrganizerProfile;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import com.event.backend.modules.invoice.repository.InvoiceSequenceRepository;
import com.event.backend.modules.invoice.repository.OrganizerProfileRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.approvedModeB;
import static com.event.backend.modules.booking.BookingFixture.billable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InvoiceServiceTest {

    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final InvoiceRepository invoiceRepository = mock(InvoiceRepository.class);
    private final InvoiceSequenceRepository sequenceRepository = mock(InvoiceSequenceRepository.class);
    private final OrganizerProfileRepository profileRepository = mock(OrganizerProfileRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final InvoiceService service = new InvoiceService(bookingRepository, invoiceRepository,
            sequenceRepository, profileRepository, publisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final Booking booking = billable(LocalDateTime.now(BackendApplication.TIME_ZONE).minusHours(1));
    private final UUID organizerId = booking.getEvent().getOrganizer().getId();

    @Test
    void organizerWithoutVatIssuesInvoiceOfZonePrice() {
        stored();
        when(sequenceRepository.next(LocalDateTime.now(BackendApplication.TIME_ZONE).getYear())).thenReturn(7);

        InvoiceView result = service.issue(organizerId, booking.getId());

        assertThat(result.number()).isEqualTo("INV-%d-0007".formatted(LocalDateTime.now(BackendApplication.TIME_ZONE).getYear()));
        assertThat(result.subtotal()).isEqualByComparingTo("1500.00");
        assertThat(result.vatRate()).isEqualByComparingTo("0");
        assertThat(result.vatAmount()).isEqualByComparingTo("0");
        assertThat(result.total()).isEqualByComparingTo("1500.00");
        assertThat(result.sellerVatRegistered()).isFalse();
        assertThat(result.sellerTaxId()).isNull();
        assertThat(result.issuedBy()).isEqualTo(Invoice.IssuedBy.ORGANIZER);
        assertThat(result.boothCode()).isEqualTo("A05");
        assertThat(result.bookingId()).isEqualTo(booking.getId());
        verify(publisher).publishEvent(any(InvoiceNotice.class));
    }

    @Test
    void vatRegisteredOrganizerAddsSevenPercentOnTop() {
        stored();
        vat("1234567890123");

        InvoiceView result = service.issue(organizerId, booking.getId());

        assertThat(result.subtotal()).isEqualByComparingTo("1500.00");
        assertThat(result.vatRate()).isEqualByComparingTo("7");
        assertThat(result.vatAmount()).isEqualByComparingTo("105.00");
        assertThat(result.total()).isEqualByComparingTo("1605.00");
        assertThat(result.sellerVatRegistered()).isTrue();
        assertThat(result.sellerTaxId()).isEqualTo("1234567890123");
    }

    @Test
    void vatIsRoundedHalfUpToSatang() {
        stored();
        vat("1234567890123");
        booking.getZone().setPrice(new BigDecimal("1234.50"));

        InvoiceView result = service.issue(organizerId, booking.getId());

        // 1234.50 x 7% = 86.415
        assertThat(result.vatAmount()).isEqualByComparingTo("86.42");
        assertThat(result.total()).isEqualByComparingTo("1320.92");
    }

    @Test
    void paymentIsDueThreeBusinessDayAfterIssue() {
        stored();

        InvoiceView result = service.issue(organizerId, booking.getId());

        assertThat(result.dueAt()).isEqualTo(BusinessDay.add(result.issuedAt(), 3));
    }

    @Test
    void invoiceIsSavedWithSnapshotAndVendorIsNotified() {
        stored();
        vat("1234567890123");

        service.issue(organizerId, booking.getId());

        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getBooking()).isSameAs(booking);
        assertThat(saved.getValue().isSellerVatRegistered()).isTrue();
        ArgumentCaptor<InvoiceNotice> notice = ArgumentCaptor.forClass(InvoiceNotice.class);
        verify(publisher).publishEvent(notice.capture());
        assertThat(notice.getValue().type()).isEqualTo(InvoiceNotice.Type.ISSUED);
        assertThat(notice.getValue().recipientEmail()).isEqualTo("vendor@example.com");
        assertThat(notice.getValue().total()).isEqualByComparingTo("1605.00");
        assertThat(notice.getValue().invoiceNumber()).isEqualTo(saved.getValue().getNumber());
    }

    @Test
    void invoiceOfSomeoneElseIsNotFound() {
        stored();

        assertFailure(() -> service.issue(UUID.randomUUID(), booking.getId()),
                HttpStatus.NOT_FOUND, "ไม่พบการจอง");
        assertNothingIssued();
    }

    @Test
    void unknownBookingIsNotFound() {
        assertFailure(() -> service.issue(organizerId, UUID.randomUUID()), HttpStatus.NOT_FOUND, "ไม่พบการจอง");
        assertNothingIssued();
    }

    @Test
    void onlyApprovedBookingGetsInvoice() {
        stored();
        for (Booking.Status status : new Booking.Status[]{Booking.Status.PENDING_APPROVAL,
                Booking.Status.REJECTED, Booking.Status.CANCELLED}) {
            booking.setStatus(status);

            assertFailure(() -> service.issue(organizerId, booking.getId()),
                    HttpStatus.CONFLICT, "ออกใบแจ้งหนี้ได้เฉพาะการจองที่อนุมัติแล้ว");
        }
        assertNothingIssued();
    }

    @Test
    void bookingWithoutBoothHasNoInvoiceYet() {
        stored();
        booking.setBooth(null);

        assertFailure(() -> service.issue(organizerId, booking.getId()),
                HttpStatus.CONFLICT, "การจองนี้ยังไม่ได้จัดสรรบูธ ออกใบแจ้งหนี้ไม่ได้");
        assertNothingIssued();
    }

    @Test
    void finishedEventTakesNoInvoice() {
        stored();
        booking.getEvent().setStatus(Event.Status.CANCELLED);

        assertFailure(() -> service.issue(organizerId, booking.getId()),
                HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว ออกใบแจ้งหนี้ไม่ได้");
        assertNothingIssued();
    }

    @Test
    void endedEventTakesNoInvoice() {
        stored();
        booking.getEvent().setEndDate(LocalDate.now().minusDays(1));

        assertFailure(() -> service.issue(organizerId, booking.getId()),
                HttpStatus.CONFLICT, "ออกใบแจ้งหนี้ไม่ได้ งานจบไปแล้ว");
        assertNothingIssued();
    }

    @Test
    void oneInvoicePerBooking() {
        stored();
        when(invoiceRepository.existsByBooking_Id(booking.getId())).thenReturn(true);

        assertFailure(() -> service.issue(organizerId, booking.getId()),
                HttpStatus.CONFLICT, "การจองนี้ออกใบแจ้งหนี้แล้ว");
        assertNothingIssued();
    }

    @Test
    void raceLostToAnotherInvoiceIsConflictToo() {
        stored();
        when(invoiceRepository.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("Duplicate entry for key 'uk_invoice_booking'"));

        assertFailure(() -> service.issue(organizerId, booking.getId()),
                HttpStatus.CONFLICT, "การจองนี้ออกใบแจ้งหนี้แล้ว");
        verifyNoInteractions(publisher);
    }

    @Test
    void autoIssueHappensWhenEventIsAutoAndBookingHasBooth() {
        booking.getEvent().setInvoiceMode(Event.InvoiceMode.AUTO);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

        service.autoIssue(booking, now);

        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getIssuedBy()).isEqualTo(Invoice.IssuedBy.AUTO);
        assertThat(saved.getValue().getIssuedAt()).isEqualTo(now);
        verify(publisher).publishEvent(any(InvoiceNotice.class));
    }

    @Test
    void manualEventIsNotIssuedAutomatically() {
        booking.getEvent().setInvoiceMode(Event.InvoiceMode.MANUAL);

        service.autoIssue(booking, LocalDateTime.now(BackendApplication.TIME_ZONE));

        assertNothingIssued();
    }

    @Test
    void autoEventWaitsForBoothBeforeIssuing() {
        Booking modeB = approvedModeB(LocalDateTime.now(BackendApplication.TIME_ZONE));
        modeB.getEvent().setInvoiceMode(Event.InvoiceMode.AUTO);

        service.autoIssue(modeB, LocalDateTime.now(BackendApplication.TIME_ZONE));

        assertNothingIssued();
    }

    @Test
    void overdueIssueIsMarkedAsSystemIssued() {
        service.issueOverdue(booking, LocalDateTime.now(BackendApplication.TIME_ZONE));

        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getIssuedBy()).isEqualTo(Invoice.IssuedBy.OVERDUE);
    }

    private void stored() {
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(sequenceRepository.next(any(Integer.class))).thenReturn(1);
    }

    private void vat(String taxId) {
        OrganizerProfile profile = new OrganizerProfile(organizerId);
        profile.setVatRegistered(true);
        profile.setTaxId(taxId);
        when(profileRepository.findById(organizerId)).thenReturn(Optional.of(profile));
    }

    private void assertNothingIssued() {
        verify(invoiceRepository, never()).saveAndFlush(any());
        verifyNoInteractions(publisher, sequenceRepository);
    }

    private static void assertFailure(ThrowingCallable action, HttpStatus status, String message) {
        assertThatThrownBy(action)
                .hasMessage(message)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status));
    }
}
