package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AccountSuspendRequest;
import com.event.backend.modules.admin.dto.DisputeDetail;
import com.event.backend.modules.admin.dto.DisputeUpdateRequest;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.entity.TransactionCaseNote;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminDisputeService {

    private final TransactionCaseRepository transactionCaseRepository;
    private final RefundRepository refundRepository;
    private final UserAccountRepository userAccountRepository;
    private final AccountSuspensionRepository accountSuspensionRepository;
    private final AccountStatusService accountStatusService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public DisputeDetail detail(UUID id) {
        return DisputeDetail.from(transactionCaseRepository.findById(id).orElseThrow(AdminDisputeService::notFound));
    }

    @Transactional
    public DisputeDetail update(UUID adminId, UUID id, DisputeUpdateRequest request) {
        String note = trimToNull(request.note());
        TransactionCase.Status target = request.status();
        String reason = reasonOf(target, trimToNull(request.reason()), note);
        validate(note, target, reason);

        TransactionCase found = transactionCaseRepository.findByIdForUpdate(id)
                .orElseThrow(AdminDisputeService::notFound);
        if (target != null) {
            checkTransition(found, target);
        }
        // ล็อกบัญชีผู้จัดงานก่อนอ่านข้อมูลอื่น จะได้เห็นการระงับล่าสุด
        UserAccount organizer = target == TransactionCase.Status.ESCALATED
                ? userAccountRepository.findByIdForUpdate(found.getOrganizer().getId())
                        .orElseThrow(AdminDisputeService::notFound)
                : null;
        // ถูกปลดระงับแล้ว (อุทธรณ์ผ่านหรือ Admin เปิดใช้งาน) ส่งระงับจากเคสเดิมซ้ำได้
        if (organizer != null && found.getStatus() == TransactionCase.Status.ESCALATED
                && organizer.getStatus() != UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.CONFLICT, "ข้อพิพาทนี้ส่งไประงับบัญชีแล้ว");
        }
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

        if (note != null) {
            addNote(found, admin, note, now);
            auditLogService.recordDisputeAction(admin, found.getId(), found.getCode(),
                    AuditLogService.DisputeAction.DISPUTE_NOTE, null);
        }
        if (organizer != null) {
            found.setSuspension(suspend(adminId, organizer, reason));
        }
        if (target != null) {
            found.setStatus(target);
            found.setResolutionNote(reason);
            if (target == TransactionCase.Status.RESOLVED) {
                found.setClosedBy(admin);
                found.setClosedAt(now);
            }
            auditLogService.recordDisputeAction(admin, found.getId(), found.getCode(), actionOf(target), reason);
        }
        return DisputeDetail.from(found);
    }

    /** มาตรการหลังไกล่เกลี่ยไม่สำเร็จใช้หมายเหตุเป็นเหตุผลได้ แต่การปิดข้อพิพาทต้องระบุ reason เอง */
    private static String reasonOf(TransactionCase.Status target, String reason, String note) {
        boolean measure = target == TransactionCase.Status.MONITORING || target == TransactionCase.Status.ESCALATED;
        return reason == null && measure ? note : reason;
    }

    private static void validate(String note, TransactionCase.Status target, String reason) {
        if (target == TransactionCase.Status.OPEN) {
            throw new BusinessException("status ต้องเป็น RESOLVED, MONITORING หรือ ESCALATED");
        }
        if (target == null && note == null) {
            throw new BusinessException("ต้องระบุ note หรือ status");
        }
        if (target != null && reason == null) {
            throw new BusinessException(target == TransactionCase.Status.RESOLVED
                    ? "ต้องระบุเหตุผลเมื่อปิดข้อพิพาท"
                    : "ต้องระบุหมายเหตุ");
        }
        if (target == null && reason != null) {
            throw new BusinessException("reason ใช้คู่กับ status เท่านั้น");
        }
    }

    private void checkTransition(TransactionCase found, TransactionCase.Status target) {
        if (found.getStatus() == TransactionCase.Status.RESOLVED) {
            throw new BusinessException(HttpStatus.CONFLICT, "ข้อพิพาทนี้ปิดแล้ว");
        }
        // เคสรวมคำร้องเรียนมีสลิปอยู่ที่รายการคืนเงินแต่ละรายการ ตรวจจากรายการแทน
        if (target == TransactionCase.Status.RESOLVED && found.getVendor() == null) {
            if (refundRepository.existsByDisputeCase_IdAndStatus(found.getId(), Refund.Status.PENDING)) {
                throw new BusinessException(HttpStatus.CONFLICT, "ยังมีรายการคืนเงินในเคสนี้ที่ยังไม่ได้คืน");
            }
            return;
        }
        if (target == TransactionCase.Status.RESOLVED && found.getEvidenceKey() == null) {
            throw new BusinessException(HttpStatus.CONFLICT, "ต้องมีสลิปคืนเงินจากผู้จัดงานก่อนปิดข้อพิพาท");
        }
    }

    /** ผู้จัดงานที่ถูกระงับอยู่แล้วไม่ระงับซ้ำ แค่ผูกการระงับเดิมกับเคส */
    private AccountSuspension suspend(UUID adminId, UserAccount organizer, String reason) {
        if (organizer.getStatus() == UserAccount.Status.ACTIVE) {
            accountStatusService.suspend(adminId, organizer.getId(),
                    new AccountSuspendRequest(AccountSuspension.Type.TEMPORARY, reason));
        }
        return accountSuspensionRepository.findByUser_IdAndLiftedAtIsNull(organizer.getId()).stream()
                .findFirst()
                .orElse(null);
    }

    private static void addNote(TransactionCase found, UserAccount author, String detail, LocalDateTime now) {
        TransactionCaseNote note = new TransactionCaseNote();
        note.setTransactionCase(found);
        note.setAuthor(author);
        note.setDetail(detail);
        note.setCreatedAt(now);
        found.getNoteList().add(note);
    }

    private static AuditLogService.DisputeAction actionOf(TransactionCase.Status target) {
        return switch (target) {
            case RESOLVED -> AuditLogService.DisputeAction.DISPUTE_RESOLVE;
            case MONITORING -> AuditLogService.DisputeAction.DISPUTE_MONITOR;
            case ESCALATED -> AuditLogService.DisputeAction.DISPUTE_ESCALATE;
            case OPEN -> throw new IllegalStateException("OPEN ถูกปฏิเสธตั้งแต่ validate");
        };
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static BusinessException notFound() {
        return new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบข้อพิพาท");
    }
}
