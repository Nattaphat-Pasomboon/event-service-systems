package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.dto.EventStatusResult;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.payment.service.PaymentRules;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Open → Closed → Completed (REQ-39) ผู้จัดงานกดเอง หรือ EventLifecycleJob เปลี่ยนตามวัน
 * ทุกครั้งล็อกแถว Event และตรวจสถานะซ้ำ สถานะผิดลำดับได้ 409 และบันทึก audit_log เสมอ
 */
@Service
@RequiredArgsConstructor
public class EventLifecycleService {

    static final String AUTO_DETAIL = "ระบบเปลี่ยนอัตโนมัติ ";
    static final String LEFTOVER_REASON = "งานจบแล้ว การจองนี้ไม่ได้รับการพิจารณาหรือชำระเงิน";

    private final EventRepository eventRepository;
    private final AuditLogService auditLogService;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;

    @Transactional
    public EventStatusResult close(UUID organizerId, UUID eventId) {
        Event event = EventAccess.requireOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        return close(event, "ผู้จัดงานปิดรับจอง");
    }

    @Transactional
    public EventStatusResult complete(UUID organizerId, UUID eventId) {
        Event event = EventAccess.requireOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        LocalDate today = LocalDate.now(BackendApplication.TIME_ZONE);
        if (event.getStatus() == Event.Status.CLOSED && event.getEndDate() != null
                && today.isBefore(event.getEndDate())) {
            throw new BusinessException(HttpStatus.CONFLICT, "งานยังไม่จบ จบงานได้ตั้งแต่วันสิ้นสุดงาน");
        }
        return complete(event, "ผู้จัดงานจบงาน", false);
    }

    /** ใช้โดย job เท่านั้น คืน false เมื่อสถานะเปลี่ยนไปแล้วหรือยังไม่ถึงกำหนด */
    @Transactional
    public boolean autoClose(UUID eventId, LocalDate today) {
        Event event = eventRepository.findByIdForUpdate(eventId).orElse(null);
        if (event == null || event.getStatus() != Event.Status.OPEN
                || event.getStartDate() == null || event.getStartDate().isAfter(today)) {
            return false;
        }
        close(event, AUTO_DETAIL + "ถึงวันเริ่มงาน " + event.getStartDate());
        return true;
    }

    @Transactional
    public boolean autoComplete(UUID eventId, LocalDate today) {
        Event event = eventRepository.findByIdForUpdate(eventId).orElse(null);
        if (event == null || event.getStatus() != Event.Status.CLOSED
                || event.getEndDate() == null || !event.getEndDate().isBefore(today)) {
            return false;
        }
        // มีสลิปรอตรวจอยู่ ให้รอรอบหน้า งาน Completed แล้วผู้จัดงานตรวจสลิปไม่ได้
        return complete(event, AUTO_DETAIL + "พ้นวันสิ้นสุดงาน " + event.getEndDate(), true) != null;
    }

    private EventStatusResult close(Event event, String detail) {
        if (event.getStatus() != Event.Status.OPEN) {
            throw new BusinessException(HttpStatus.CONFLICT, "ปิดรับจองได้เฉพาะ Event ที่เปิดรับจองอยู่");
        }
        return change(event, Event.Status.CLOSED, AuditLogService.EventAction.EVENT_CLOSE, detail);
    }

    /** คืน null เมื่อ silent และยังมีสลิปรอตรวจ (ไม่ใช่ silent จะได้ 409) */
    private EventStatusResult complete(Event event, String detail, boolean silent) {
        if (event.getStatus() != Event.Status.CLOSED) {
            throw new BusinessException(HttpStatus.CONFLICT, "จบงานได้เฉพาะ Event ที่ปิดรับจองแล้ว");
        }
        // ล็อกการจองก่อนอ่านสลิป การส่งสลิปต้องล็อกการจองเดียวกันจึงแทรกระหว่างตรวจกับจบงานไม่ได้
        List<Booking> bookingList = bookingRepository.findByEventForUpdate(event.getId(), Booking.OPEN_STATUS);
        Map<UUID, List<Payment>> paymentOf = bookingList.isEmpty() ? Map.of()
                : paymentRepository.findByBookingIdIn(bookingList.stream().map(Booking::getId).toList()).stream()
                .collect(Collectors.groupingBy(item -> item.getInvoice().getBooking().getId()));
        boolean slipWaiting = paymentOf.values().stream().flatMap(List::stream)
                .anyMatch(payment -> payment.getStatus() == Payment.Status.PENDING);
        if (slipWaiting) {
            if (silent) {
                return null;
            }
            throw new BusinessException(HttpStatus.CONFLICT,
                    "จบงานไม่ได้ ยังมีสลิปที่รอตรวจ กรุณาตรวจสลิปให้ครบก่อน");
        }
        // งานจบแล้วไม่มี job ไหนจัดการการจองที่ค้าง ยกเลิกเฉพาะที่ยังไม่มีเงินเข้า
        // (รออนุมัติ หรือรอชำระที่ยังไม่มียอดรับรอง) รายการที่จ่ายบางส่วนแล้วต้องไม่ถูกแตะ
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        int released = 0;
        for (Booking booking : bookingList) {
            // ตัดสินจากยอดที่ผู้จัดงานรับรองแล้ว สลิปที่ถูกปฏิเสธไม่ใช่เงินที่ได้รับ
            boolean noMoney = PaymentRules.paid(paymentOf.getOrDefault(booking.getId(), List.of())).signum() == 0;
            if (noMoney && (booking.getStatus() == Booking.Status.PENDING_APPROVAL
                    || booking.getStatus() == Booking.Status.AWAITING_PAYMENT)) {
                booking.setStatus(Booking.Status.CANCELLED);
                booking.setDecidedAt(now);
                booking.setReason(LEFTOVER_REASON);
                bookingRepository.save(booking);
                released++;
            }
        }
        return change(event, Event.Status.COMPLETED, AuditLogService.EventAction.EVENT_COMPLETE,
                released == 0 ? detail : detail + " ยกเลิกการจองที่ค้าง " + released + " รายการ");
    }

    // actor ของการเปลี่ยนอัตโนมัติคือเจ้าของงาน (audit_log ต้องมีผู้กระทำ) รู้ได้จากข้อความ detail ว่าระบบทำเอง
    private EventStatusResult change(Event event, Event.Status status, AuditLogService.EventAction action,
                                     String detail) {
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        Event.Status from = event.getStatus();
        event.setStatus(status);
        eventRepository.save(event);
        auditLogService.recordEventAction(event.getOrganizer(), event.getId(), event.getCode(), action,
                from + " -> " + status + ": " + detail);
        return new EventStatusResult(event.getId(), event.getCode(), status, now);
    }
}
