package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.OrganizerDecisionRequest;
import com.event.backend.modules.admin.dto.OrganizerDecisionResponse;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizerDecisionService {

    private final OrganizerRequestRepository organizerRequestRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public OrganizerDecisionResponse decide(UUID adminId, UUID id, OrganizerDecisionRequest decision) {
        boolean approve = decision.decision() == OrganizerDecisionRequest.Decision.APPROVE;
        String topic = trimToNull(decision.rejectTopic());
        String detail = trimToNull(decision.rejectDetail());
        if (approve && (topic != null || detail != null)) {
            throw new BusinessException("การอนุมัติไม่ต้องระบุเหตุผล");
        }
        if (!approve && (topic == null || detail == null)) {
            throw new BusinessException("การปฏิเสธต้องระบุทั้งหัวข้อเหตุผลและรายละเอียด");
        }

        // ล็อกแถวไว้ ถ้า Admin สองคนตัดสินคำขอเดียวกันพร้อมกัน คนที่สองจะเห็นสถานะใหม่และได้ 409
        OrganizerRequest request = organizerRequestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำขอ"));
        if (request.getStatus() != OrganizerRequest.Status.PENDING) {
            throw new BusinessException(HttpStatus.CONFLICT, "คำขอนี้พิจารณาแล้ว");
        }
        if (approve && !checklistComplete(request)) {
            throw new BusinessException(HttpStatus.CONFLICT, "ต้องติ๊กเช็คลิสต์ให้ครบทั้ง 4 ข้อก่อนอนุมัติ");
        }
        if (approve && request.getUser().getStatus() != UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.CONFLICT, "อนุมัติไม่ได้ บัญชีผู้สมัครถูกระงับอยู่");
        }
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));

        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        request.setStatus(approve ? OrganizerRequest.Status.APPROVED : OrganizerRequest.Status.REJECTED);
        request.setReviewedBy(admin);
        request.setReviewedAt(now);
        request.setRejectTopic(approve ? null : topic);
        request.setRejectDetail(approve ? null : detail);
        organizerRequestRepository.save(request);
        markApplicant(request.getUser(), approve);

        auditLogService.recordOrganizerAction(admin, request.getId(), request.getCode(),
                approve ? AuditLogService.OrganizerAction.ORGANIZER_APPROVE
                        : AuditLogService.OrganizerAction.ORGANIZER_REJECT,
                approve ? "approved" : "rejected topic: " + topic + " detail: " + detail);
        eventPublisher.publishEvent(new OrganizerDecidedEvent(request.getCode(), request.getContactName(),
                request.getContactEmail(), request.getBusinessName(), approve, topic, detail,
                request.getUser().getId()));
        return new OrganizerDecisionResponse(request.getId(), request.getCode(), request.getStatus(), now);
    }

    /** ผลอนุมัติมีผลกับสิทธิ์ของผู้สมัคร (ดู JwtAuthFilter) เฉพาะบัญชีที่สมัครด้วย role ORGANIZER */
    private void markApplicant(UserAccount applicant, boolean approve) {
        if (applicant.getRole() != UserAccount.Role.ORGANIZER) {
            return;
        }
        applicant.setOrganizerStatus(approve ? UserAccount.OrganizerStatus.APPROVED
                : UserAccount.OrganizerStatus.REJECTED);
        userAccountRepository.save(applicant);
    }

    private static boolean checklistComplete(OrganizerRequest request) {
        return request.isDataComplete() && request.isDocumentValid()
                && request.isNameMatched() && request.isHistoryTrusted();
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
