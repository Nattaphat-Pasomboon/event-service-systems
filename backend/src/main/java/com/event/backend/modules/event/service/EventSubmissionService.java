package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.admin.service.AdminEventService;
import com.event.backend.modules.event.dto.EventSubmissionResponse;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.invoice.entity.OrganizerProfile;
import com.event.backend.modules.invoice.repository.OrganizerProfileRepository;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.repository.RefundRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.stream.Collectors;

/** ผู้จัดงานส่ง Event (Draft) ตรวจ หรือแก้ตามที่ถูกส่งกลับแล้วส่งตรวจใหม่ */
@Service
@RequiredArgsConstructor
public class EventSubmissionService {

    static final int REVIEW_BUSINESS_DAYS = 3;

    private final EventRepository eventRepository;
    private final EventReviewRepository eventReviewRepository;
    private final AdminEventService adminEventService;
    private final RefundRepository refundRepository;
    private final OrganizerProfileRepository organizerProfileRepository;
    private final AuditLogService auditLogService;

    @Transactional
    public EventSubmissionResponse submit(UUID organizerId, UUID id) {
        // ล็อกแถวไว้ กันกดส่งซ้ำพร้อมกันแล้วเกิดแถวรอตรวจสองแถว
        Event event = EventAccess.requireOwned(eventRepository.findByIdForUpdate(id), organizerId);
        if (event.getStatus() != Event.Status.DRAFT) {
            throw new BusinessException(HttpStatus.CONFLICT, "ส่งตรวจได้เฉพาะ Event ที่เป็น Draft");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        if (refundRepository.existsByBooking_Event_Organizer_IdAndStatusAndDueAtLessThan(organizerId,
                Refund.Status.PENDING, now)) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "ส่งตรวจไม่ได้ มีรายการคืนเงินที่เลยกำหนด กรุณาคืนเงินให้ครบก่อน");
        }
        if (refundRepository.existsOpenDispute(organizerId)) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "ส่งตรวจไม่ได้ มีการคืนเงินที่ผู้ค้าโต้แย้งและรอ Admin ตัดสิน");
        }
        requireComplete(event.getId());
        // ผู้ค้ามีเวลาจ่าย 3 วันทำการ งานที่เปิดจองจึงต้องมีที่ให้โอนตั้งแต่แรก
        if (!organizerProfileRepository.findById(organizerId)
                .map(OrganizerProfile::canReceivePayment).orElse(false)) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "ส่งตรวจไม่ได้ กรุณาตั้งบัญชีธนาคารหรือพร้อมเพย์ในโปรไฟล์ผู้จัดงานก่อน");
        }
        EventReview review = new EventReview();
        review.setEvent(event);
        review.setSubmittedAt(now);
        review.setReviewDueAt(BusinessDay.add(now, REVIEW_BUSINESS_DAYS));
        eventReviewRepository.save(review);
        event.setStatus(Event.Status.PENDING_APPROVAL);
        eventRepository.save(event);
        auditLogService.recordEventAction(event.getOrganizer(), event.getId(), event.getCode(),
                AuditLogService.EventAction.EVENT_SUBMIT, "DRAFT -> PENDING_APPROVAL");
        return new EventSubmissionResponse(event.getId(), event.getCode(), event.getStatus(),
                review.getSubmittedAt(), review.getReviewDueAt());
    }

    /** ใช้รายการตรวจชุดเดียวกับที่ Admin ใช้ตอนอนุมัติ ไม่ให้ส่ง Event ที่ข้อมูลยังไม่ครบเข้าคิวตรวจ */
    private void requireComplete(UUID id) {
        String failed = adminEventService.detail(id).checklist().stream()
                .filter(item -> !item.passed())
                .map(EventDetail.CheckItem::label)
                .collect(Collectors.joining(", "));
        if (!failed.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "ส่งตรวจไม่ได้ ข้อมูลยังไม่ครบ: " + failed);
        }
    }
}
