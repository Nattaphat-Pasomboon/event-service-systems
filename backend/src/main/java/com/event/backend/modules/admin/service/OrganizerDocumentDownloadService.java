package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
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
public class OrganizerDocumentDownloadService {

    private final OrganizerRequestRepository organizerRequestRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final EncryptedFileStore encryptedFileStore;
    private final TransactionOperations transaction;

    public record DocumentFile(String name, String contentType, byte[] content) {
    }

    private record Target(UserAccount admin, UUID requestId, String code, OrganizerDocument.Type type,
                          String fileKey) {
    }

    /**
     * ถอดรหัสเอกสารหนึ่งไฟล์ให้ Admin และบันทึก audit_log เพราะเป็นข้อมูลส่วนบุคคล
     * อ่านไฟล์นอก transaction ถ้า MinIO ช้าจะไม่ถือ connection ค้างไว้
     */
    public DocumentFile download(UUID adminId, UUID requestId, UUID documentId) {
        Target target = transaction.execute(status -> find(adminId, requestId, documentId));
        byte[] content = encryptedFileStore.get(target.fileKey());
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException(HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ"));
        transaction.executeWithoutResult(status -> auditLogService.recordOrganizerAction(target.admin(),
                target.requestId(), target.code(), AuditLogService.OrganizerAction.ORGANIZER_DOCUMENT_VIEW,
                "type " + target.type().name()));
        return new DocumentFile("%s-%s.%s".formatted(target.code(), target.type().name(), type.extension()),
                type.contentType(), content);
    }

    private Target find(UUID adminId, UUID requestId, UUID documentId) {
        OrganizerRequest request = organizerRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำขอ"));
        OrganizerDocument document = request.getDocumentList().stream()
                .filter(candidate -> candidate.getId().equals(documentId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบเอกสารของคำขอนี้"));
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        return new Target(admin, request.getId(), request.getCode(), document.getType(), document.getFileKey());
    }
}
