package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.dto.EventCancelResult;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.entity.RefundHistory;
import com.event.backend.modules.refund.repository.RefundHistoryRepository;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.refund.service.RefundNotice;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * ผู้จัดงานยกเลิก Event (ไม่ลบข้อมูล) ยกเลิกการจองที่ยังเปิดอยู่ทั้งหมด สร้างรายการคืนเงินเต็มจำนวนที่ผู้ค้าโอนมา
 * และแจ้งผู้ค้าทุกรายหลัง commit
 */
@Service
@RequiredArgsConstructor
public class EventCancellationService {

    /** ผู้จัดงานต้องคืนเงินภายในกี่วันทำการ */
    public static final int REFUND_BUSINESS_DAY = 7;
    private static final String BOOKING_REASON = "ผู้จัดงานยกเลิกงาน: ";

    private final EventRepository eventRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final RefundHistoryRepository historyRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogService auditLogService;

    @Transactional
    public EventCancelResult cancel(UUID organizerId, UUID eventId, String reason) {
        String cleanReason = reason == null ? "" : reason.strip();
        if (cleanReason.isEmpty()) {
            throw new BusinessException("ต้องใส่เหตุผลการยกเลิก");
        }
        // ล็อก Event แล้วล็อกการจองทุกรายการก่อนอ่านสลิป การส่งและตรวจสลิปต้องล็อกการจองเดียวกันจึงแทรกไม่ได้
        Event event = EventAccess.requireOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        requireCancellable(event, now);
        List<Booking> bookingList = bookingRepository.findByEventForUpdate(eventId, Booking.OPEN_STATUS);

        Event.Status from = event.getStatus();
        event.setStatus(Event.Status.CANCELLED);
        event.setCancelReason(cleanReason);
        event.setCancelledAt(now);
        eventRepository.save(event);
        auditLogService.recordEventAction(event.getOrganizer(), event.getId(), event.getCode(),
                AuditLogService.EventAction.EVENT_CANCEL, from + " -> CANCELLED reason: " + cleanReason);

        Map<UUID, List<Payment>> paymentOf = bookingList.isEmpty() ? Map.of()
                : paymentRepository.findByBookingIdIn(bookingList.stream().map(Booking::getId).toList()).stream()
                .collect(Collectors.groupingBy(item -> item.getInvoice().getBooking().getId()));
        LocalDateTime dueAt = BusinessDay.add(now, REFUND_BUSINESS_DAY);
        BigDecimal refundTotal = BigDecimal.ZERO.setScale(2);
        int refundCount = 0;
        for (Booking booking : bookingList) {
            booking.setStatus(Booking.Status.CANCELLED);
            booking.setReason(BOOKING_REASON + cleanReason);
            bookingRepository.save(booking);

            BigDecimal verified = BigDecimal.ZERO.setScale(2);
            BigDecimal unverified = BigDecimal.ZERO.setScale(2);
            BigDecimal invoiceTotal = BigDecimal.ZERO.setScale(2);
            for (Payment payment : paymentOf.getOrDefault(booking.getId(), List.of())) {
                invoiceTotal = payment.getInvoice().getTotal();
                if (payment.getStatus() == Payment.Status.PENDING) {
                    // เงินอาจโอนมาแล้วแต่ยังไม่ได้ตรวจ นับเป็นยอดต้องคืนและแยกบอกให้ผู้จัดงานตรวจก่อนโอน
                    unverified = unverified.add(payment.getAmount());
                } else if (payment.getVerifiedAmount() != null) {
                    // รวมสลิปที่ถูกปฏิเสธเพราะยอดไม่ครบด้วย เงินส่วนนั้นรับมาแล้วจริง
                    verified = verified.add(payment.getVerifiedAmount());
                }
            }
            // ยอดในสลิปที่ยังไม่ตรวจเป็นตัวเลขที่ผู้ค้ากรอกเอง นับได้ไม่เกินยอดค้างของใบแจ้งหนี้
            unverified = unverified.min(invoiceTotal.subtract(verified).max(BigDecimal.ZERO.setScale(2)));
            BigDecimal amount = verified.add(unverified);
            if (amount.signum() > 0) {
                Refund refund = new Refund();
                refund.setBooking(booking);
                refund.setAmount(amount);
                refund.setUnverifiedAmount(unverified);
                refund.setDueAt(dueAt);
                refund.setCreatedAt(now);
                refundRepository.save(refund);
                historyRepository.save(RefundHistory.of(refund, RefundHistory.Action.CREATED,
                        event.getOrganizer(), null, now));
                refundTotal = refundTotal.add(amount);
                refundCount++;
            }
            eventPublisher.publishEvent(RefundNotice.of(RefundNotice.Type.EVENT_CANCELLED, booking,
                    amount.signum() > 0 ? amount : null, unverified, dueAt, cleanReason));
        }
        return new EventCancelResult(event.getId(), event.getStatus(), now, bookingList.size(), refundCount,
                refundTotal, refundCount == 0 ? null : dueAt);
    }

    private static void requireCancellable(Event event, LocalDateTime now) {
        if (event.getStatus() == Event.Status.CANCELLED) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event นี้ถูกยกเลิกแล้ว");
        }
        if (event.getStatus() == Event.Status.COMPLETED
                || event.getEndDate() != null && now.toLocalDate().isAfter(event.getEndDate())) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event จบแล้ว ยกเลิกไม่ได้");
        }
    }
}
