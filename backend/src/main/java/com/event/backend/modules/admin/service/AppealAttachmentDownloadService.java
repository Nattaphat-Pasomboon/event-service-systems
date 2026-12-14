package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.entity.AppealAttachment;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AppealAttachmentDownloadService {

    private final AppealRepository appealRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final EncryptedFileStore encryptedFileStore;
    private final TransactionOperations transaction;

    public record AttachmentFile(String name, String contentType, byte[] content) {
    }

    private record Target(UserAccount admin, UUID appealId, String code, String fileKey) {
    }

    /**
     * ถอดรหัสหลักฐานหนึ่งไฟล์ให้ Admin และบันทึก audit_log เพราะอาจมีข้อมูลส่วนบุคคล
     * อ่านไฟล์นอก transaction ถ้า MinIO ช้าจะไม่ถือ connection ค้างไว้
     */
    public AttachmentFile download(UUID adminId, UUID appealId, UUID attachmentId) {
        Target target = transaction.execute(status -> find(adminId, appealId, attachmentId));
        byte[] content = encryptedFileStore.get(target.fileKey());
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException(HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ"));
        transaction.executeWithoutResult(status -> auditLogService.recordAppealAction(target.admin(),
                target.appealId(), target.code(), AuditLogService.AppealAction.APPEAL_ATTACHMENT_VIEW,
                "attachment " + attachmentId));
        return new AttachmentFile("%s-%s.%s".formatted(target.code(), attachmentId, type.extension()),
                type.contentType(), content);
    }

    private Target find(UUID adminId, UUID appealId, UUID attachmentId) {
        Appeal appeal = appealRepository.findById(appealId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำอุทธรณ์"));
        AppealAttachment attachment = appeal.getAttachmentList().stream()
                .filter(candidate -> candidate.getId().equals(attachmentId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบหลักฐานของคำอุทธรณ์นี้"));
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        return new Target(admin, appeal.getId(), appeal.getCode(), attachment.getFileKey());
    }
}
