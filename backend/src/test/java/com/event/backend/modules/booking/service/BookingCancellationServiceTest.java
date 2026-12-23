package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.dto.CancellationPreview;
import com.event.backend.modules.booking.dto.CancellationResult;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventCancellationRule;
import com.event.backend.modules.event.repository.EventCancellationRuleRepository;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.repository.RefundHistoryRepository;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingCancellationServiceTest {

    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final EventCancellationRuleRepository ruleRepository = mock(EventCancellationRuleRepository.class);
    private final RefundRepository refundRepository = mock(RefundRepository.class);
    private final RefundHistoryRepository historyRepository = mock(RefundHistoryRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final BookingCancellationService service = new BookingCancellationService(bookingRepository,
            paymentRepository, ruleRepository, refundRepository, historyRepository, userAccountRepository,
            publisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final LocalDate today = LocalDate.now(BackendApplication.TIME_ZONE);
    private final Booking booking = billable(LocalDateTime.now(BackendApplication.TIME_ZONE).minusDays(2));
    private final Event event = booking.getEvent();
    private final UUID vendorId = booking.getVendor().getId();

    {
        booking.setStatus(Booking.Status.PAID);
        event.setStartDate(today.plusDays(20));
        event.setEndDate(today.plusDays(21));
        when(bookingRepository.findById(booking.getId())).thenReturn(Optional.of(booking));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(ruleRepository.findByEvent_IdOrderByDaysBeforeDesc(event.getId()))
                .thenReturn(List.of(rule(14, 100), rule(7, 50)));
        when(paymentRepository.findByBookingIdIn(List.of(booking.getId()))).thenReturn(List.of(confirmed("1605.00")));
        when(refundRepository.save(any(Refund.class))).thenAnswer(call -> {
            Refund saved = call.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
    }

    @Test
    void previewShowsRefundBeforeConfirming() {
        CancellationPreview preview = service.preview(vendorId, booking.getId());

        assertThat(preview.canCancel()).isTrue();
        assertThat(preview.daysBeforeEvent()).isEqualTo(20);
        assertThat(preview.refundPercent()).isEqualTo(100);
        assertThat(preview.paidAmount()).isEqualByComparingTo("1605.00");
        assertThat(preview.refundAmount()).isEqualByComparingTo("1605.00");
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void expiredBookingWithVerifiedMoneyRefundsByEventRulesWithoutActor() {
        event.setStartDate(today.plusDays(10));
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

        Refund refund = service.refundExpired(booking, List.of(confirmed("1605.00")), now);

        assertThat(refund.getAmount()).isEqualByComparingTo("802.50");
        verify(refundRepository).save(refund);
        ArgumentCaptor<com.event.backend.modules.refund.entity.RefundHistory> history =
                ArgumentCaptor.forClass(com.event.backend.modules.refund.entity.RefundHistory.class);
        verify(historyRepository).save(history.capture());
        assertThat(history.getValue().getActor()).isNull();
    }

    @Test
    void expiredBookingWithNoVerifiedMoneyOrNoRuleCreatesNoRefund() {
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

        assertThat(service.refundExpired(booking, List.of(), now)).isNull();
        event.setStartDate(today.plusDays(3));
        assertThat(service.refundExpired(booking, List.of(confirmed("1605.00")), now)).isNull();
        verify(refundRepository, never()).save(any());
    }

    @Test
    void percentFollowsTheLatestRuleTheVendorStillMeets() {
        // 14 วันพอดีได้เต็ม 13 วันได้ครึ่ง 7 วันพอดีได้ครึ่ง 6 วันไม่ได้คืน
        assertThat(percentWhenDaysLeft(14)).isEqualTo(100);
        assertThat(percentWhenDaysLeft(13)).isEqualTo(50);
        assertThat(percentWhenDaysLeft(7)).isEqualTo(50);
        assertThat(percentWhenDaysLeft(6)).isZero();
        assertThat(percentWhenDaysLeft(1)).isZero();
    }

    @Test
    void cancelFreesTheBoothCreatesRefundAndTellsBothSides() {
        event.setStartDate(today.plusDays(10));

        CancellationResult result = service.cancel(vendorId, booking.getId(), "  ติดธุระ  ");

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(booking.getReason()).isEqualTo("ผู้ค้ายกเลิก: ติดธุระ");
        assertThat(result.refundPercent()).isEqualTo(50);
        assertThat(result.refundAmount()).isEqualByComparingTo("802.50");
        assertThat(result.refundId()).isNotNull();
        ArgumentCaptor<Refund> refund = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepository).save(refund.capture());
        assertThat(refund.getValue().getAmount()).isEqualByComparingTo("802.50");
        assertThat(refund.getValue().getUnverifiedAmount()).isEqualByComparingTo("0");
        assertThat(refund.getValue().getDueAt()).isAfter(LocalDateTime.now(BackendApplication.TIME_ZONE).plusDays(6));
        assertThat(result.refundDueAt()).isEqualTo(refund.getValue().getDueAt());
        ArgumentCaptor<CancellationNotice> notice = ArgumentCaptor.forClass(CancellationNotice.class);
        verify(publisher, times(2)).publishEvent(notice.capture());
        assertThat(notice.getAllValues()).extracting(CancellationNotice::type)
                .containsExactly(CancellationNotice.Type.VENDOR_CONFIRMED, CancellationNotice.Type.ORGANIZER_NOTIFIED);
    }

    @Test
    void nothingPaidMeansNoRefundAndNoStartDateLimit() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        event.setStartDate(today);
        when(paymentRepository.findByBookingIdIn(List.of(booking.getId()))).thenReturn(List.of());

        CancellationResult result = service.cancel(vendorId, booking.getId(), "เปลี่ยนใจ");

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        assertThat(result.refundAmount()).isEqualByComparingTo("0");
        assertThat(result.refundId()).isNull();
        verify(refundRepository, never()).save(any());
    }

    @Test
    void partialPaymentIsRefundedByTheSameRule() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        when(paymentRepository.findByBookingIdIn(List.of(booking.getId()))).thenReturn(List.of(confirmed("1000.00")));

        CancellationResult result = service.cancel(vendorId, booking.getId(), "ยกเลิก");

        assertThat(result.refundAmount()).isEqualByComparingTo("1000.00");
    }

    @Test
    void refusedWhenSlipIsWaitingOrEventStartedOrAlreadyCancelled() {
        Payment waiting = confirmed("0.00");
        waiting.setStatus(Payment.Status.PENDING);
        waiting.setVerifiedAmount(null);
        when(paymentRepository.findByBookingIdIn(List.of(booking.getId()))).thenReturn(List.of(waiting));
        assertConflict("สลิปรอ");

        when(paymentRepository.findByBookingIdIn(List.of(booking.getId()))).thenReturn(List.of(confirmed("1605.00")));
        event.setStartDate(today);
        assertConflict("ก่อนวันเริ่มงาน");

        event.setStartDate(today.plusDays(20));
        event.setStatus(Event.Status.CANCELLED);
        assertConflict("Event จบหรือถูกยกเลิก");

        event.setStatus(Event.Status.OPEN);
        booking.setStatus(Booking.Status.CANCELLED);
        assertConflict("ยกเลิกไม่ได้");

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.CANCELLED);
        verify(refundRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void onlyTheOwnerCanCancelAndReasonIsRequired() {
        assertThatThrownBy(() -> service.cancel(UUID.randomUUID(), booking.getId(), "x"))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.preview(UUID.randomUUID(), booking.getId()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.cancel(vendorId, booking.getId(), "  "))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.PAID);
    }

    private int percentWhenDaysLeft(int days) {
        event.setStartDate(today.plusDays(days));
        return service.preview(vendorId, booking.getId()).refundPercent();
    }

    private void assertConflict(String message) {
        assertThatThrownBy(() -> service.cancel(vendorId, booking.getId(), "ยกเลิก"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.getMessage()).contains(message);
                });
        assertThat(service.preview(vendorId, booking.getId()).canCancel()).isFalse();
    }

    private static EventCancellationRule rule(int daysBefore, int percent) {
        EventCancellationRule rule = new EventCancellationRule();
        rule.setDaysBefore(daysBefore);
        rule.setRefundPercent(percent);
        return rule;
    }

    private static Payment confirmed(String verified) {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setStatus(Payment.Status.CONFIRMED);
        payment.setAmount(new BigDecimal(verified));
        payment.setVerifiedAmount(new BigDecimal(verified));
        return payment;
    }
}
