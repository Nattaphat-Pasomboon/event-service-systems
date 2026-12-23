package com.event.backend.modules.payment.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import com.event.backend.modules.payment.dto.PaymentPage;
import com.event.backend.modules.payment.dto.PaymentVerify;
import com.event.backend.modules.payment.dto.PaymentView;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static com.event.backend.modules.payment.PaymentFixture.PDF;
import static com.event.backend.modules.payment.PaymentFixture.PNG;
import static com.event.backend.modules.payment.PaymentFixture.invoiceOf;
import static com.event.backend.modules.payment.PaymentFixture.pending;
import static com.event.backend.modules.payment.PaymentFixture.rejected;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private boolean inTransaction;

    private org.springframework.transaction.support.TransactionOperations trackingTransaction() {
        return new org.springframework.transaction.support.TransactionOperations() {
            @Override
            public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> action) {
                inTransaction = true;
                try {
                    return action.doInTransaction(new org.springframework.transaction.support.SimpleTransactionStatus());
                } finally {
                    inTransaction = false;
                }
            }
        };
    }

    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final InvoiceRepository invoiceRepository = mock(InvoiceRepository.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final EncryptedFileStore fileStore = mock(EncryptedFileStore.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final com.event.backend.modules.booking.service.BookingCancellationService cancellationService =
            mock(com.event.backend.modules.booking.service.BookingCancellationService.class);
    private final PaymentService service = new PaymentService(paymentRepository, invoiceRepository,
            bookingRepository, userAccountRepository, fileStore, publisher, cancellationService,
            trackingTransaction(), java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
    private final Booking booking = billable(now.minusDays(1));
    private final Invoice invoice = invoiceOf(booking, now.plusDays(2));
    private final UUID vendorId = booking.getVendor().getId();
    private final UserAccount organizer = booking.getEvent().getOrganizer();
    private final UUID organizerId = organizer.getId();

    // ---------- ผู้ค้าส่งสลิป ----------

    @Test
    void vendorSubmitsFirstSlip() {
        stored(List.of());

        PaymentView result = service.submit(vendorId, invoice.getId(), new BigDecimal("1500"), png());

        assertThat(result.attemptNo()).isEqualTo(1);
        assertThat(result.status()).isEqualTo(Payment.Status.PENDING);
        assertThat(result.amount()).isEqualByComparingTo("1500.00");
        assertThat(result.verifiedAmount()).isNull();
        assertThat(result.invoiceTotal()).isEqualByComparingTo("1500.00");
        assertThat(result.paidAmount()).isEqualByComparingTo("0");
        assertThat(result.remainingAmount()).isEqualByComparingTo("1500.00");
        assertThat(result.payDueAt()).isEqualTo(invoice.getDueAt());
        assertThat(result.bookingStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        assertThat(result.boothCode()).isEqualTo("A05");
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(fileStore).put(key.capture(), eq(PNG));
        assertThat(key.getValue()).startsWith("payment-slip/" + invoice.getId() + "/").endsWith(".png");
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getSlipKey()).isEqualTo(key.getValue());
        assertThat(saved.getValue().getSubmittedAt()).isAfterOrEqualTo(now);
        assertThat(saved.getValue().getVerifiedAmount()).isNull();
    }

    @Test
    void organizerIsToldAboutSlipWaitingForReview() {
        stored(List.of());

        service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png());

        PaymentNotice notice = publishedNotice();
        assertThat(notice.type()).isEqualTo(PaymentNotice.Type.SLIP_SUBMITTED);
        assertThat(notice.recipientEmail()).isEqualTo(organizer.getEmail());
        assertThat(notice.attemptNo()).isEqualTo(1);
        assertThat(notice.amount()).isEqualByComparingTo("1500.00");
    }

    @Test
    void pdfSlipIsAccepted() {
        stored(List.of());

        service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"),
                new MockMultipartFile("file", "slip.pdf", "application/pdf", PDF));

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(fileStore).put(key.capture(), eq(PDF));
        assertThat(key.getValue()).endsWith(".pdf");
    }

    @Test
    void slipAfterRejectionIsNextAttemptAndCountsPaidAmount() {
        Payment first = rejected(invoice, 1, "1000.00", "1000.00", now.minusHours(2), organizer);
        stored(List.of(first));

        PaymentView result = service.submit(vendorId, invoice.getId(), new BigDecimal("500.00"), png());

        assertThat(result.attemptNo()).isEqualTo(2);
        assertThat(result.paidAmount()).isEqualByComparingTo("1000.00");
        assertThat(result.remainingAmount()).isEqualByComparingTo("500.00");
    }

    @Test
    void thirdSlipIsAllowed() {
        stored(List.of(rejected(invoice, 1, "100.00", "0.00", now.minusHours(3), organizer),
                rejected(invoice, 2, "100.00", "0.00", now.minusHours(2), organizer)));

        assertThat(service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()).attemptNo())
                .isEqualTo(3);
    }

    @Test
    void fourthSlipIsRefused() {
        stored(List.of(rejected(invoice, 1, "100.00", "0.00", now.minusHours(4), organizer),
                rejected(invoice, 2, "100.00", "0.00", now.minusHours(3), organizer),
                rejected(invoice, 3, "100.00", "0.00", now.minusHours(2), organizer)));

        assertConflict(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()),
                "ครบ 3 ครั้ง");
    }

    @Test
    void secondSlipWhileFirstIsWaitingIsRefused() {
        stored(List.of(pending(invoice, 1, "1500.00", now.minusHours(1))));

        assertConflict(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()),
                "รอผู้จัดงานตรวจ");
    }

    @Test
    void slipAfterDeadlineIsRefused() {
        Invoice overdue = invoiceOf(booking, now.minusMinutes(1));
        when(invoiceRepository.findByIdForShare(overdue.getId())).thenReturn(Optional.of(overdue));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(paymentRepository.findByInvoice_IdOrderByAttemptNo(overdue.getId())).thenReturn(List.of());

        assertConflict(() -> service.submit(vendorId, overdue.getId(), new BigDecimal("1500.00"), png()),
                "เลยกำหนด");
        verifyNoInteractions(fileStore);
    }

    @Test
    void slipAfterOriginalDeadlineIsAllowedWithinExtendedDeadline() {
        Invoice overdue = invoiceOf(booking, now.minusDays(1));
        Payment late = rejected(overdue, 1, "1500.00", "0.00", now.minusMinutes(5), organizer);
        when(invoiceRepository.findByIdForShare(overdue.getId())).thenReturn(Optional.of(overdue));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(paymentRepository.findByInvoice_IdOrderByAttemptNo(overdue.getId())).thenReturn(List.of(late));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(call -> call.getArgument(0));

        PaymentView result = service.submit(vendorId, overdue.getId(), new BigDecimal("1500.00"), png());

        assertThat(result.attemptNo()).isEqualTo(2);
        assertThat(result.payDueAt()).isAfter(now);
    }

    @Test
    void slipAfterExtendedDeadlineIsRefused() {
        Invoice overdue = invoiceOf(booking, now.minusDays(10));
        Payment late = rejected(overdue, 1, "1500.00", "0.00", now.minusDays(5), organizer);
        when(invoiceRepository.findByIdForShare(overdue.getId())).thenReturn(Optional.of(overdue));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(paymentRepository.findByInvoice_IdOrderByAttemptNo(overdue.getId())).thenReturn(List.of(late));

        assertConflict(() -> service.submit(vendorId, overdue.getId(), new BigDecimal("1500.00"), png()),
                "เลยกำหนด");
    }

    @Test
    void anotherVendorCannotSubmitForTheInvoice() {
        stored(List.of());

        assertThatThrownBy(() -> service.submit(UUID.randomUUID(), invoice.getId(), new BigDecimal("1500.00"), png()))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(fileStore);
        verify(paymentRepository, never()).saveAndFlush(any());
    }

    @Test
    void unknownInvoiceIsNotFound() {
        when(invoiceRepository.findByIdForShare(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submit(vendorId, UUID.randomUUID(), new BigDecimal("1500.00"), png()))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void bookingThatIsNotAwaitingPaymentRefusesSlip() {
        for (Booking.Status status : List.of(Booking.Status.PAID, Booking.Status.CANCELLED,
                Booking.Status.PENDING_APPROVAL, Booking.Status.REJECTED)) {
            booking.setStatus(status);
            stored(List.of());

            assertThatThrownBy(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()))
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        }
        verifyNoInteractions(fileStore);
    }

    @Test
    void paidBookingSaysAlreadyPaid() {
        booking.setStatus(Booking.Status.PAID);
        stored(List.of());

        assertConflict(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()),
                "ชำระเงินแล้ว");
    }

    @Test
    void endedOrCancelledEventRefusesSlip() {
        for (Event.Status status : List.of(Event.Status.COMPLETED, Event.Status.CANCELLED)) {
            booking.getEvent().setStatus(status);
            stored(List.of());

            assertConflict(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()),
                    "Event จบหรือถูกยกเลิก");
        }
    }

    @Test
    void closedEventStillTakesSlip() {
        booking.getEvent().setStatus(Event.Status.CLOSED);
        stored(List.of());

        assertThat(service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()).attemptNo())
                .isEqualTo(1);
    }

    @Test
    void amountMustBePositiveWithTwoDecimalsAndInRange() {
        for (BigDecimal amount : new BigDecimal[]{null, BigDecimal.ZERO, new BigDecimal("-1"),
                new BigDecimal("1500.001"), new BigDecimal("100000000"), new BigDecimal("99999999.995")}) {
            assertThatThrownBy(() -> service.submit(vendorId, invoice.getId(), amount, png()))
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        verifyNoInteractions(invoiceRepository, bookingRepository, fileStore);
    }

    @Test
    void amountWithTrailingZerosIsAccepted() {
        stored(List.of());

        assertThat(service.submit(vendorId, invoice.getId(), new BigDecimal("1500.0000"), png()).amount())
                .isEqualByComparingTo("1500.00");
        assertThat(service.submit(vendorId, invoice.getId(), new BigDecimal("99999999.99"), png()).amount())
                .isEqualByComparingTo("99999999.99");
    }

    @Test
    void emptyOversizedAndWrongTypeFilesAreRefused() {
        MockMultipartFile empty = new MockMultipartFile("file", "slip.png", "image/png", new byte[0]);
        MockMultipartFile big = new MockMultipartFile("file", "slip.png", "image/png", new byte[5 * 1024 * 1024 + 1]);
        MockMultipartFile text = new MockMultipartFile("file", "slip.png", "image/png", "hello".getBytes());

        for (MockMultipartFile file : List.of(empty, big, text)) {
            assertThatThrownBy(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), file))
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        assertThatThrownBy(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), big))
                .hasMessageContaining("5 MB");
        verifyNoInteractions(invoiceRepository, bookingRepository, fileStore);
    }

    @Test
    void slipOfExactlyFiveMegabyteIsAccepted() {
        stored(List.of());
        byte[] content = new byte[5 * 1024 * 1024];
        System.arraycopy(PNG, 0, content, 0, PNG.length);

        assertThat(service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"),
                new MockMultipartFile("file", "slip.png", "image/png", content)).attemptNo()).isEqualTo(1);
    }

    @Test
    void concurrentSubmitLosesToUniqueKeyAndRemovesItsFile() {
        stored(List.of());
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenThrow(new DataIntegrityViolationException("dup"));

        assertConflict(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()),
                "พร้อมกัน");

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        verify(fileStore).put(stored.capture(), any());
        verify(fileStore).delete(stored.getValue());
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void failedFileRemovalDoesNotHideTheConflict() {
        stored(List.of());
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenThrow(new DataIntegrityViolationException("dup"));
        doThrow(new BusinessException(HttpStatus.BAD_GATEWAY, "ลบไฟล์ไม่สำเร็จ")).when(fileStore).delete(anyString());

        assertConflict(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()),
                "พร้อมกัน");
    }

    @Test
    void unexpectedFailureAfterStoringAlsoRemovesTheFile() {
        stored(List.of());
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()))
                .isInstanceOf(IllegalStateException.class);

        verify(fileStore).delete(anyString());
    }

    @Test
    void storageFailureStopsBeforeAnyRowIsWritten() {
        stored(List.of());
        doThrow(new BusinessException(HttpStatus.BAD_GATEWAY, "บันทึกไฟล์ไม่สำเร็จ")).when(fileStore).put(anyString(), any());

        assertThatThrownBy(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(paymentRepository, never()).saveAndFlush(any());
    }

    @Test
    void slipIsUploadedOutsideTheTransactionAndRemovedWhenTheRecheckFails() {
        stored(List.of());
        // การจองถูกยกเลิกระหว่างที่กำลังอัปโหลด
        org.mockito.Mockito.doAnswer(call -> {
            assertThat(inTransaction).isFalse();
            booking.setStatus(Booking.Status.CANCELLED);
            return null;
        }).when(fileStore).put(anyString(), any());

        assertThatThrownBy(() -> service.submit(vendorId, invoice.getId(), new BigDecimal("1500.00"), png()))
                .isInstanceOf(BusinessException.class);

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(fileStore).put(key.capture(), any());
        verify(fileStore).delete(key.getValue());
        verify(paymentRepository, never()).saveAndFlush(any());
    }

    // ---------- ผู้จัดงานตรวจสลิป ----------

    @Test
    void confirmingFullSlipMarksBookingPaid() {
        Payment slip = waiting(1, "1500.00");

        PaymentView result = service.verify(organizerId, slip.getId(), confirm(null));

        assertThat(result.status()).isEqualTo(Payment.Status.CONFIRMED);
        assertThat(result.verifiedAmount()).isEqualByComparingTo("1500.00");
        assertThat(result.paidAmount()).isEqualByComparingTo("1500.00");
        assertThat(result.remainingAmount()).isEqualByComparingTo("0");
        assertThat(result.bookingStatus()).isEqualTo(Booking.Status.PAID);
        assertThat(result.payDueAt()).isNull();
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PAID);
        assertThat(slip.getReviewedAt()).isAfterOrEqualTo(now);
        assertThat(slip.getReviewedBy()).isSameAs(organizer);
        verify(bookingRepository).save(booking);
        verify(paymentRepository).save(slip);
        PaymentNotice notice = publishedNotice();
        assertThat(notice.type()).isEqualTo(PaymentNotice.Type.CONFIRMED);
        assertThat(notice.recipientEmail()).isEqualTo(booking.getVendor().getEmail());
        // รหัสเช็คอิน: อีเมลได้รหัสจริง ฐานข้อมูลเก็บเฉพาะ hash
        assertThat(notice.checkinToken()).hasSize(43);
        assertThat(booking.getCheckinTokenHash())
                .isEqualTo(com.event.backend.modules.checkin.service.CheckinToken.hash(notice.checkinToken()))
                .isNotEqualTo(notice.checkinToken());
    }

    @Test
    void rejectedOrPendingBookingGetsNoCheckinToken() {
        Payment slip = waiting(1, "1000.00");

        service.verify(organizerId, slip.getId(), new PaymentVerify(PaymentVerify.Decision.REJECT, "ยอดไม่ครบ", null));

        assertThat(booking.getCheckinTokenHash()).isNull();
        assertThat(publishedNotice().checkinToken()).isEmpty();
    }

    @Test
    void confirmingSlipOfMoreThanInvoiceRecordsOnlyWhatIsOwedAndRefundsTheExcess() {
        Payment slip = waiting(1, "2000.00");
        com.event.backend.modules.refund.entity.Refund refund = new com.event.backend.modules.refund.entity.Refund();
        refund.setAmount(new BigDecimal("500.00"));
        refund.setDueAt(now.plusDays(7));
        when(cancellationService.refundOverpayment(any(), any(), any(), any())).thenReturn(refund);

        PaymentView result = service.verify(organizerId, slip.getId(), confirm(new BigDecimal("2000.00")));

        assertThat(result.verifiedAmount()).isEqualByComparingTo("1500.00");
        assertThat(result.paidAmount()).isEqualByComparingTo("1500.00");
        assertThat(result.remainingAmount()).isEqualByComparingTo("0");
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PAID);
        verify(cancellationService).refundOverpayment(eq(booking), argThat(value -> value.compareTo(new BigDecimal("500.00")) == 0),
                any(), any());
        PaymentNotice notice = publishedNotice();
        assertThat(notice.remaining()).isEqualByComparingTo("500.00");
        assertThat(PaymentMailer.message(notice)).contains("โอนเกินมา 500.00 บาท");
    }

    @Test
    void exactPaymentCreatesNoExcessRefund() {
        Payment slip = waiting(1, "1500.00");

        service.verify(organizerId, slip.getId(), confirm(null));

        verify(cancellationService, never()).refundOverpayment(any(), any(), any(), any());
        assertThat(publishedNotice().remaining()).isNull();
    }

    @Test
    void topUpThatOverpaysRefundsOnlyTheExcessOverWhatIsStillOwed() {
        Payment first = rejected(invoice, 1, "1000.00", "1000.00", now.minusHours(3), organizer);
        Payment slip = waiting(2, "800.00", first);

        PaymentView result = service.verify(organizerId, slip.getId(), confirm(null));

        assertThat(result.verifiedAmount()).isEqualByComparingTo("500.00");
        assertThat(result.paidAmount()).isEqualByComparingTo("1500.00");
        verify(cancellationService).refundOverpayment(eq(booking), argThat(value -> value.compareTo(new BigDecimal("300.00")) == 0),
                any(), any());
    }

    @Test
    void confirmingTopUpSlipCompletesPaymentWithEarlierPartialAmount() {
        Payment first = rejected(invoice, 1, "1000.00", "1000.00", now.minusHours(3), organizer);
        Payment slip = waiting(2, "500.00", first);

        PaymentView result = service.verify(organizerId, slip.getId(), confirm(null));

        assertThat(result.paidAmount()).isEqualByComparingTo("1500.00");
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PAID);
    }

    @Test
    void confirmingShortSlipIsRefusedAndNothingChanges() {
        Payment slip = waiting(1, "1000.00");

        assertThatThrownBy(() -> service.verify(organizerId, slip.getId(), confirm(null)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getMessage()).contains("1000.00", "1500.00", "ปฏิเสธ");
                });
        assertThat(slip.getStatus()).isEqualTo(Payment.Status.PENDING);
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        verify(paymentRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void confirmingWithLowerVerifiedAmountThanInvoiceIsRefused() {
        Payment slip = waiting(1, "1500.00");

        assertThatThrownBy(() -> service.verify(organizerId, slip.getId(), confirm(new BigDecimal("1499.99"))))
                .isInstanceOf(BusinessException.class);
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
    }

    @Test
    void verifiedAmountCannotExceedWhatVendorDeclared() {
        Payment slip = waiting(1, "1000.00");

        assertThatThrownBy(() -> service.verify(organizerId, slip.getId(), confirm(new BigDecimal("1500.00"))))
                .hasMessageContaining("ไม่เกินยอดที่ผู้ค้าระบุ");
        assertThatThrownBy(() -> service.verify(organizerId, slip.getId(),
                reject("ยอดไม่ตรง", new BigDecimal("1000.01")))).hasMessageContaining("ไม่เกินยอดที่ผู้ค้าระบุ");
    }

    @Test
    void confirmationDoesNotTakeAReason() {
        Payment slip = waiting(1, "1500.00");

        assertThatThrownBy(() -> service.verify(organizerId, slip.getId(),
                new PaymentVerify(PaymentVerify.Decision.CONFIRM, "ดีมาก", null)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(paymentRepository);
    }

    @Test
    void rejectionNeedsAReason() {
        for (String reason : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> service.verify(organizerId, UUID.randomUUID(),
                    new PaymentVerify(PaymentVerify.Decision.REJECT, reason, null)))
                    .isInstanceOfSatisfying(BusinessException.class, ex -> {
                        assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(ex.getMessage()).contains("ระบุเหตุผล");
                    });
        }
        verifyNoInteractions(paymentRepository);
    }

    @Test
    void rejectingKeepsBookingOpenAndTellsVendorWhenToPayAgain() {
        Payment slip = waiting(1, "1500.00");

        PaymentView result = service.verify(organizerId, slip.getId(), reject("  รูปไม่ชัด  ", null));

        assertThat(result.status()).isEqualTo(Payment.Status.REJECTED);
        assertThat(result.rejectReason()).isEqualTo("รูปไม่ชัด");
        assertThat(result.verifiedAmount()).isEqualByComparingTo("0");
        assertThat(result.remainingAmount()).isEqualByComparingTo("1500.00");
        assertThat(result.bookingStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        assertThat(slip.getReviewedAt()).isAfterOrEqualTo(now);
        verify(bookingRepository, never()).save(any());
        PaymentNotice notice = publishedNotice();
        assertThat(notice.type()).isEqualTo(PaymentNotice.Type.REJECTED);
        assertThat(notice.recipientEmail()).isEqualTo(booking.getVendor().getEmail());
        assertThat(notice.reason()).isEqualTo("รูปไม่ชัด");
        assertThat(notice.remaining()).isEqualByComparingTo("1500.00");
        assertThat(notice.payDueAt()).isEqualTo(result.payDueAt());
    }

    @Test
    void newDeadlineAfterRejectionIsLaterOfOriginalAndRejectionPlusOneBusinessDay() {
        Invoice overdue = invoiceOf(booking, now.minusDays(1));
        Payment slip = waiting(overdue, 1, "1500.00");

        PaymentView result = service.verify(organizerId, slip.getId(), reject("ยอดไม่ตรง", null));

        assertThat(result.payDueAt()).isAfter(now.plusHours(23)).isBeforeOrEqualTo(now.plusDays(4));
    }

    @Test
    void deadlineStaysOriginalWhenRejectedEarly() {
        Invoice farDue = invoiceOf(booking, now.plusDays(20));
        Payment slip = waiting(farDue, 1, "1500.00");

        assertThat(service.verify(organizerId, slip.getId(), reject("ยอดไม่ตรง", null)).payDueAt())
                .isEqualTo(farDue.getDueAt());
    }

    @Test
    void rejectingShortSlipRecordsReceivedAmountAndAsksForTheRest() {
        Payment slip = waiting(1, "1000.00");

        PaymentView result = service.verify(organizerId, slip.getId(), reject("โอนไม่ครบ", new BigDecimal("1000")));

        assertThat(result.verifiedAmount()).isEqualByComparingTo("1000.00");
        assertThat(result.paidAmount()).isEqualByComparingTo("1000.00");
        assertThat(result.remainingAmount()).isEqualByComparingTo("500.00");
        assertThat(publishedNotice().remaining()).isEqualByComparingTo("500.00");
    }

    @Test
    void rejectingWhenReceivedAmountAlreadyCoversInvoiceIsRefused() {
        Payment slip = waiting(1, "1500.00");

        assertThatThrownBy(() -> service.verify(organizerId, slip.getId(),
                reject("ไม่พอใจ", new BigDecimal("1500.00"))))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getMessage()).contains("ยืนยันแทน");
                });
        assertThat(slip.getStatus()).isEqualTo(Payment.Status.PENDING);
    }

    @Test
    void thirdRejectionCancelsBooking() {
        Payment first = rejected(invoice, 1, "100.00", "0.00", now.minusHours(5), organizer);
        Payment second = rejected(invoice, 2, "100.00", "0.00", now.minusHours(3), organizer);
        Payment slip = waiting(3, "100.00", first, second);

        PaymentView result = service.verify(organizerId, slip.getId(), reject("ปลอม", null));

        assertThat(result.status()).isEqualTo(Payment.Status.REJECTED);
        assertThat(result.bookingStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(result.payDueAt()).isNull();
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(booking.getReason()).isEqualTo(PaymentService.CANCEL_ATTEMPT);
        verify(bookingRepository).save(booking);
        PaymentNotice notice = publishedNotice();
        assertThat(notice.type()).isEqualTo(PaymentNotice.Type.CANCELLED);
        assertThat(notice.reason()).contains("ปลอม");
        verify(publisher).publishEvent(any(PaymentNotice.class));
    }

    @Test
    void secondRejectionDoesNotCancel() {
        Payment first = rejected(invoice, 1, "100.00", "0.00", now.minusHours(3), organizer);
        Payment slip = waiting(2, "100.00", first);

        service.verify(organizerId, slip.getId(), reject("ปลอม", null));

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
    }

    @Test
    void thirdSlipCanStillBeConfirmed() {
        Payment first = rejected(invoice, 1, "100.00", "0.00", now.minusHours(5), organizer);
        Payment second = rejected(invoice, 2, "100.00", "0.00", now.minusHours(3), organizer);
        Payment slip = waiting(3, "1500.00", first, second);

        service.verify(organizerId, slip.getId(), confirm(null));

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PAID);
    }

    @Test
    void organizerOfAnotherEventSeesNothing() {
        Payment slip = waiting(1, "1500.00");

        assertThatThrownBy(() -> service.verify(UUID.randomUUID(), slip.getId(), confirm(null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(slip.getStatus()).isEqualTo(Payment.Status.PENDING);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void unknownPaymentIsNotFound() {
        when(paymentRepository.findByIdForUpdate(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.verify(organizerId, UUID.randomUUID(), confirm(null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void slipThatWasAlreadyReviewedIsConflict() {
        Payment slip = rejected(invoice, 1, "1500.00", "0.00", now.minusHours(1), organizer);
        locked(slip);

        assertConflict(() -> service.verify(organizerId, slip.getId(), confirm(null)), "ตรวจแล้ว");
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void bookingNoLongerAwaitingPaymentRefusesReview() {
        for (Booking.Status status : List.of(Booking.Status.CANCELLED, Booking.Status.PAID)) {
            booking.setStatus(status);
            Payment slip = waiting(1, "1500.00");

            assertThatThrownBy(() -> service.verify(organizerId, slip.getId(), confirm(null)))
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
            assertThat(slip.getStatus()).isEqualTo(Payment.Status.PENDING);
        }
    }

    // ---------- รายการสลิปของผู้จัดงาน ----------

    @Test
    void listReturnsPageWithAmountsOfEachInvoice() {
        Payment first = rejected(invoice, 1, "1000.00", "1000.00", now.minusHours(3), organizer);
        Payment slip = pending(invoice, 2, "500.00", now.minusHours(1));
        when(paymentRepository.findByOrganizer(eq(organizerId), eq(Payment.Status.PENDING), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(slip), org.springframework.data.domain.PageRequest.of(0, 20), 1));
        when(paymentRepository.findByInvoiceIdIn(List.of(invoice.getId()))).thenReturn(List.of(first, slip));

        PaymentPage page = service.list(organizerId, Payment.Status.PENDING, 0, 20);

        assertThat(page.totalElement()).isEqualTo(1);
        assertThat(page.itemList()).hasSize(1);
        PaymentView view = page.itemList().get(0);
        assertThat(view.attemptNo()).isEqualTo(2);
        assertThat(view.paidAmount()).isEqualByComparingTo("1000.00");
        assertThat(view.remainingAmount()).isEqualByComparingTo("500.00");
        assertThat(view.vendorName()).isEqualTo("ผู้ค้า");
    }

    @Test
    void vendorSeesOwnSlipsWithRejectReasonAndTheNewDeadline() {
        Payment first = rejected(invoice, 1, "1000.00", "0.00", now.minusHours(3), organizer);
        first.setRejectReason("ยอดไม่ตรง");
        when(paymentRepository.findByVendor(eq(booking.getVendor().getId()), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first), org.springframework.data.domain.PageRequest.of(0, 20), 1));
        when(paymentRepository.findByInvoiceIdIn(List.of(invoice.getId()))).thenReturn(List.of(first));

        PaymentPage page = service.listOfVendor(booking.getVendor().getId(), 0, 20);

        PaymentView view = page.itemList().get(0);
        assertThat(view.status()).isEqualTo(Payment.Status.REJECTED);
        assertThat(view.rejectReason()).isEqualTo("ยอดไม่ตรง");
        assertThat(view.remainingAmount()).isEqualByComparingTo("1500.00");
        assertThat(view.payDueAt()).isNotNull();
        assertThatThrownBy(() -> service.listOfVendor(booking.getVendor().getId(), 0, 101))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void listRejectsBadPaging() {
        for (int[] paging : new int[][]{{-1, 20}, {0, 0}, {0, 101}, {Integer.MAX_VALUE, 100}}) {
            assertThatThrownBy(() -> service.list(organizerId, null, paging[0], paging[1]))
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        verifyNoInteractions(paymentRepository);
    }

    // ---------- helper ----------

    private void stored(List<Payment> history) {
        when(invoiceRepository.findByIdForShare(invoice.getId())).thenReturn(Optional.of(invoice));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(paymentRepository.findByInvoice_IdOrderByAttemptNo(invoice.getId())).thenReturn(history);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(call -> call.getArgument(0));
    }

    private Payment waiting(int attemptNo, String amount, Payment... earlier) {
        return waiting(invoice, attemptNo, amount, earlier);
    }

    private Payment waiting(Invoice target, int attemptNo, String amount, Payment... earlier) {
        Payment slip = pending(target, attemptNo, amount, now.minusHours(1));
        locked(slip);
        List<Payment> history = new java.util.ArrayList<>(List.of(earlier));
        history.add(slip);
        when(paymentRepository.findByInvoice_IdOrderByAttemptNo(target.getId())).thenReturn(history);
        return slip;
    }

    private void locked(Payment slip) {
        when(paymentRepository.findByIdForUpdate(slip.getId())).thenReturn(Optional.of(slip));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(userAccountRepository.getReferenceById(organizerId)).thenReturn(organizer);
    }

    private PaymentNotice publishedNotice() {
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(event.capture());
        return (PaymentNotice) event.getValue();
    }

    private static PaymentVerify confirm(BigDecimal verified) {
        return new PaymentVerify(PaymentVerify.Decision.CONFIRM, null, verified);
    }

    private static PaymentVerify reject(String reason, BigDecimal verified) {
        return new PaymentVerify(PaymentVerify.Decision.REJECT, reason, verified);
    }

    private static MockMultipartFile png() {
        return new MockMultipartFile("file", "slip.png", "image/png", PNG);
    }

    private static void assertConflict(Runnable call, String message) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class, ex -> {
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(ex.getMessage()).contains(message);
        });
    }
}
