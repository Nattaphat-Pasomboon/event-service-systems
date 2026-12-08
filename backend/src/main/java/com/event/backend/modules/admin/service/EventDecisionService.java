package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.EventApprovalRequest;
import com.event.backend.modules.admin.dto.EventApprovalResponse;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EventDecisionService {

    private final EventRepository eventRepository;
    private final EventReviewRepository eventReviewRepository;
    private final UserAccountRepository userAccountRepository;
    private final AdminEventService adminEventService;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public EventApprovalResponse decide(UUID adminId, UUID id, EventApprovalRequest decision) {
        boolean approve = decision.decision() == EventApprovalRequest.Decision.APPROVE;
        String fixSection = trimToNull(decision.fixSection());
        String reason = trimToNull(decision.reason());
        if (approve && (fixSection != null || reason != null)) {
            throw new BusinessException("การอนุมัติไม่ต้องระบุจุดที่ต้องแก้และเหตุผล");
        }
        if (!approve && (fixSection == null || reason == null)) {
            throw new BusinessException("การส่งกลับต้องระบุทั้งจุดที่ต้องแก้และเหตุผล");
        }

        // ล็อกแถวไว้ ถ้า Admin สองคนตัดสิน Event เดียวกันพร้อมกัน คนที่สองจะเห็นสถานะใหม่และได้ 409
        Event event = eventRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event"));
        EventReview review = eventReviewRepository
                .findFirstByEvent_IdAndResultIsNullOrderBySubmittedAtDescIdDesc(id)
                .filter(found -> event.getStatus() == Event.Status.PENDING_APPROVAL)
                .orElseThrow(() -> new BusinessException(HttpStatus.CONFLICT, "Event นี้ไม่ได้อยู่ระหว่างรออนุมัติ"));
        if (approve) {
            UserAccount owner = event.getOrganizer();
            if (owner != null && owner.getStatus() != UserAccount.Status.ACTIVE) {
                throw new BusinessException(HttpStatus.CONFLICT, "อนุมัติไม่ได้ บัญชีผู้จัดงานถูกระงับอยู่");
            }
            requireChecklistPassed(id);
        }
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));

        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        review.setResult(approve ? EventReview.Result.APPROVED : EventReview.Result.RETURNED);
        review.setFixSection(fixSection);
        review.setReason(reason);
        review.setReviewedBy(admin);
        review.setReviewedAt(now);
        eventReviewRepository.save(review);
        event.setStatus(approve ? Event.Status.OPEN : Event.Status.DRAFT);
        eventRepository.save(event);

        auditLogService.recordEventAction(admin, event.getId(), event.getCode(),
                approve ? AuditLogService.EventAction.EVENT_APPROVE : AuditLogService.EventAction.EVENT_REJECT,
                approve ? "approved" : "returned section: " + fixSection + " reason: " + reason);
        UserAccount organizer = event.getOrganizer();
        eventPublisher.publishEvent(new EventDecidedEvent(event.getCode(), event.getName(),
                organizer == null ? null : organizer.getDisplayName(),
                organizer == null ? null : organizer.getEmail(), approve, fixSection, reason));
        return new EventApprovalResponse(event.getId(), event.getCode(), event.getStatus(), now);
    }

    /** อนุมัติได้เมื่อรายการตรวจที่ระบบคำนวณผ่านครบ ไม่เช่นนั้นให้ส่งกลับเป็น Draft */
    private void requireChecklistPassed(UUID id) {
        String failed = adminEventService.detail(id).checklist().stream()
                .filter(item -> !item.passed())
                .map(EventDetail.CheckItem::label)
                .collect(Collectors.joining(", "));
        if (!failed.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "อนุมัติไม่ได้ ข้อมูลยังไม่ครบ: " + failed);
        }
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
