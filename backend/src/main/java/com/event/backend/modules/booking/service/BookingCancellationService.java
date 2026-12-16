package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.booking.dto.CancellationPreview;
import com.event.backend.modules.booking.dto.CancellationResult;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventCancellationRule;
import com.event.backend.modules.event.repository.EventCancellationRuleRepository;
import com.event.backend.modules.event.service.EventCancellationService;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.payment.service.PaymentRules;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.entity.RefundHistory;
import com.event.backend.modules.refund.repository.RefundHistoryRepository;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * ผู้ค้ายกเลิกการจองของตัวเอง ยอดคืนคือ % ตามเงื่อนไขของงาน คูณยอดที่ผู้จัดงานรับรองแล้วจริง
 * สถานะ CANCELLED ทำให้บูธว่างและโควตาโซนคืนเอง และไม่ถูกนับเป็นไม่เข้าร่วมเพราะ No-show นับเฉพาะ PAID
 */
@Service
@RequiredArgsConstructor
public class BookingCancellationService {

    private static final String REASON_PREFIX = "ผู้ค้ายกเลิก: ";
    private static final List<Event.Status> ACTIVE = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final EventCancellationRuleRepository ruleRepository;
    private final RefundRepository refundRepository;
    private final RefundHistoryRepository historyRepository;
    private final UserAccountRepository userAccountRepository;
    private final ApplicationEventPublisher eventPublisher;

    private record Assessment(Long daysLeft, int percent, BigDecimal paid, BigDecimal refund, String blocked) {
    }

    @Transactional(readOnly = true)
    public CancellationPreview preview(UUID vendorId, UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .filter(found -> found.getVendor().getId().equals(vendorId))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการจอง"));
        Assessment assessment = assess(booking, today());
        return new CancellationPreview(booking.getId(), booking.getStatus(), booking.getEvent().getStartDate(),
                assessment.daysLeft(), assessment.percent(), assessment.paid(), assessment.refund(),
                assessment.blocked() == null, assessment.blocked());
    }

    // READ_COMMITTED เพราะต้องเห็นสถานะและสลิปล่าสุดหลังได้ล็อก ไม่ใช่ snapshot เก่า
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CancellationResult cancel(UUID vendorId, UUID bookingId, String reason) {
        String cleanReason = reason == null ? "" : reason.strip();
        if (cleanReason.isEmpty()) {
            throw new BusinessException("ต้องระบุเหตุผลการยกเลิก");
        }
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .filter(found -> found.getVendor().getId().equals(vendorId))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการจอง"));
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        Assessment assessment = assess(booking, now.toLocalDate());
        if (assessment.blocked() != null) {
            throw new BusinessException(HttpStatus.CONFLICT, assessment.blocked());
        }

        booking.setStatus(Booking.Status.CANCELLED);
        booking.setReason(REASON_PREFIX + cleanReason);
        bookingRepository.save(booking);

        Refund refund = null;
        if (assessment.refund().signum() > 0) {
            refund = newRefund(booking, assessment.refund(), userAccountRepository.getReferenceById(vendorId),
                    "ผู้ค้ายกเลิก คืน " + assessment.percent() + "%", now);
        }
        BigDecimal amount = refund == null ? null : refund.getAmount();
        LocalDateTime dueAt = refund == null ? null : refund.getDueAt();
        eventPublisher.publishEvent(CancellationNotice.of(CancellationNotice.Type.VENDOR_CONFIRMED, booking,
                amount, dueAt, cleanReason));
        eventPublisher.publishEvent(CancellationNotice.of(CancellationNotice.Type.ORGANIZER_NOTIFIED, booking,
                amount, dueAt, cleanReason));
        return new CancellationResult(booking.getId(), booking.getStatus(), assessment.percent(),
                assessment.refund(), refund == null ? null : refund.getId(), dueAt);
    }

    /**
     * การจองที่รอชำระหมดอายุทั้งที่ผู้จัดงานรับรองเงินไปแล้วบางส่วน คืนตามเงื่อนไขของงานเหมือนผู้ค้ายกเลิกเอง
     * ผู้เรียกถือล็อกแถวการจองและต้องเรียกก่อนเปลี่ยนสถานะ คืน null เมื่อไม่มีเงินที่ต้องคืน
     */
    public Refund refundExpired(Booking booking, List<Payment> history, LocalDateTime now) {
        BigDecimal paid = PaymentRules.paid(history);
        if (paid.signum() == 0) {
            return null;
        }
        Event event = booking.getEvent();
        Long daysLeft = event.getStartDate() == null ? null
                : ChronoUnit.DAYS.between(now.toLocalDate(), event.getStartDate());
        int percent = percentOf(event.getId(), daysLeft);
        BigDecimal amount = paid.multiply(BigDecimal.valueOf(percent))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (amount.signum() == 0) {
            return null;
        }
        return newRefund(booking, amount, null, "การจองหมดอายุ คืน " + percent + "% ของยอดที่รับรองแล้ว", now);
    }

    /** ผู้ค้าโอนเกินยอดใบแจ้งหนี้ คืนส่วนเกินเต็มจำนวน เรียกในธุรกรรมเดียวกับที่ผู้จัดงานยืนยันสลิป */
    public Refund refundOverpayment(Booking booking, BigDecimal excess, UserAccount actor, LocalDateTime now) {
        return newRefund(booking, excess, actor, "ผู้ค้าโอนเกินยอดใบแจ้งหนี้ คืนส่วนเกินเต็มจำนวน", now);
    }

    private Refund newRefund(Booking booking, BigDecimal amount, UserAccount actor, String detail,
                             LocalDateTime now) {
        Refund refund = new Refund();
        refund.setBooking(booking);
        refund.setAmount(amount);
        refund.setDueAt(BusinessDay.add(now, EventCancellationService.REFUND_BUSINESS_DAY));
        refund.setCreatedAt(now);
        refundRepository.save(refund);
        historyRepository.save(RefundHistory.of(refund, RefundHistory.Action.CREATED, actor, detail, now));
        return refund;
    }

    private Assessment assess(Booking booking, LocalDate today) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        Event event = booking.getEvent();
        Long daysLeft = event.getStartDate() == null ? null : ChronoUnit.DAYS.between(today, event.getStartDate());
        if (!Booking.OPEN_STATUS.contains(booking.getStatus())) {
            return blocked(daysLeft, zero, "การจองนี้ยกเลิกไม่ได้ เพราะไม่ได้อยู่ในสถานะที่ยังใช้งาน");
        }
        if (!ACTIVE.contains(event.getStatus())) {
            return blocked(daysLeft, zero, "Event จบหรือถูกยกเลิกแล้ว");
        }
        List<Payment> payment = paymentRepository.findByBookingIdIn(List.of(booking.getId()));
        BigDecimal paid = PaymentRules.paid(payment);
        if (payment.stream().anyMatch(item -> item.getStatus() == Payment.Status.PENDING)) {
            return blocked(daysLeft, paid, "มีสลิปรอผู้จัดงานตรวจสอบ ยกเลิกได้หลังตรวจเสร็จ");
        }
        if (paid.signum() > 0 && daysLeft != null && daysLeft < 1) {
            return blocked(daysLeft, paid, "ยกเลิกการจองที่ชำระเงินแล้วได้ก่อนวันเริ่มงานเท่านั้น");
        }
        int percent = paid.signum() == 0 ? 0 : percentOf(event.getId(), daysLeft);
        BigDecimal refund = paid.multiply(BigDecimal.valueOf(percent))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new Assessment(daysLeft, percent, paid, refund, null);
    }

    /** เงื่อนไขที่ daysBefore น้อยกว่าหรือเท่ากับจำนวนวันที่เหลือและมากที่สุด ไม่มีเงื่อนไขที่เข้าข่ายคือไม่คืน */
    private int percentOf(UUID eventId, Long daysLeft) {
        if (daysLeft == null) {
            return 0;
        }
        return ruleRepository.findByEvent_IdOrderByDaysBeforeDesc(eventId).stream()
                .filter(rule -> daysLeft >= rule.getDaysBefore())
                .findFirst()
                .map(EventCancellationRule::getRefundPercent)
                .orElse(0);
    }

    private static Assessment blocked(Long daysLeft, BigDecimal paid, String reason) {
        return new Assessment(daysLeft, 0, paid, BigDecimal.ZERO.setScale(2), reason);
    }

    private static LocalDate today() {
        return LocalDate.now(BackendApplication.TIME_ZONE);
    }
}
