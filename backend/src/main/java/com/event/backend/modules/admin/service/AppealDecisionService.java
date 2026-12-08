package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AppealDecisionRequest;
import com.event.backend.modules.admin.dto.AppealDecisionResponse;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AppealDecisionService {

    private final AppealRepository appealRepository;
    private final UserAccountRepository userAccountRepository;
    private final AccountStatusService accountStatusService;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher eventPublisher;

    // READ_COMMITTED: หลังได้ล็อกบัญชีแล้วต้องอ่านเห็นผลที่คนอื่น commit ระหว่างที่รอล็อก
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppealDecisionResponse decide(UUID adminId, UUID id, AppealDecisionRequest decision) {
        boolean accept = decision.decision() == AppealDecisionRequest.Decision.ACCEPT;
        String reason = decision.reason().strip();
        if (reason.isEmpty()) {
            throw new BusinessException("ต้องเขียนข้อความแจ้งผู้ใช้");
        }
        // ล็อกบัญชีก่อน (ลำดับเดียวกับการระงับ/เปิดใช้งาน) Admin สองคนตัดสินพร้อมกัน คนที่สองจะได้ 409
        UUID userId = appealRepository.findUserIdById(id).orElseThrow(AppealDecisionService::notFound);
        UserAccount account = userAccountRepository.findByIdForUpdate(userId)
                .orElseThrow(AppealDecisionService::notFound);
        Appeal appeal = appealRepository.findById(id).orElseThrow(AppealDecisionService::notFound);
        if (appeal.getStatus() != Appeal.Status.PENDING) {
            throw new BusinessException(HttpStatus.CONFLICT, "คำอุทธรณ์นี้พิจารณาแล้ว");
        }
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

        if (accept && account.getStatus() != UserAccount.Status.ACTIVE) {
            // อุทธรณ์ของการระงับที่ปิดไปแล้ว ต้องไม่ปลดการระงับครั้งใหม่กว่าโดยไม่ตั้งใจ
            if (appeal.getSuspension().getLiftedAt() != null) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "การระงับที่อุทธรณ์ถูกแทนที่แล้ว บัญชีถูกระงับด้วยรายการใหม่");
            }
            accountStatusService.lift(account, admin, now);
        }
        appeal.setStatus(accept ? Appeal.Status.ACCEPTED : Appeal.Status.REJECTED);
        appeal.setDecisionNote(reason);
        appeal.setDecidedBy(admin);
        appeal.setDecidedAt(now);
        appealRepository.save(appeal);

        auditLogService.recordAppealAction(admin, appeal.getId(), appeal.getCode(),
                accept ? AuditLogService.AppealAction.APPEAL_ACCEPT : AuditLogService.AppealAction.APPEAL_REJECT,
                (accept ? "accepted" : "rejected") + " reason: " + reason);
        eventPublisher.publishEvent(new AppealDecidedEvent(appeal.getCode(), account.getEmail(),
                account.getDisplayName(), accept, reason));
        return new AppealDecisionResponse(appeal.getId(), appeal.getCode(), appeal.getStatus(),
                account.getStatus(), now);
    }

    private static BusinessException notFound() {
        return new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำอุทธรณ์");
    }
}
