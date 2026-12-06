package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.DocumentUrlResponse;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.Http;
import io.minio.MinioClient;
import io.minio.errors.MinioException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class OrganizerDocumentUrlService {

    private final OrganizerRequestRepository organizerRequestRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final MinioClient presignMinioClient;
    private final StorageProperties storageProperties;

    // เขียน constructor เองเพราะต้องเลือก client ตัวที่ชี้ public endpoint (@Primary เป็นอีกตัว)
    public OrganizerDocumentUrlService(OrganizerRequestRepository organizerRequestRepository,
                                       UserAccountRepository userAccountRepository,
                                       AuditLogService auditLogService,
                                       @Qualifier("presignMinioClient") MinioClient presignMinioClient,
                                       StorageProperties storageProperties) {
        this.organizerRequestRepository = organizerRequestRepository;
        this.userAccountRepository = userAccountRepository;
        this.auditLogService = auditLogService;
        this.presignMinioClient = presignMinioClient;
        this.storageProperties = storageProperties;
    }

    /** ออก URL อายุสั้นสำหรับเปิดเอกสารหนึ่งไฟล์ และบันทึก audit_log เพราะเป็นข้อมูลส่วนบุคคล */
    @Transactional
    public DocumentUrlResponse issue(UUID adminId, UUID requestId, UUID documentId) {
        OrganizerRequest request = organizerRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำขอ"));
        OrganizerDocument document = request.getDocumentList().stream()
                .filter(candidate -> candidate.getId().equals(documentId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบเอกสารของคำขอนี้"));
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        int minutes = storageProperties.presignExpiryMinutes();
        String url;
        try {
            url = presignMinioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Http.Method.GET)
                    .bucket(storageProperties.bucketName())
                    .object(document.getFileKey())
                    .expiry(minutes, TimeUnit.MINUTES)
                    .build());
        } catch (MinioException failure) {
            log.error("Could not sign URL for organizer document {}", document.getId(), failure);
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "สร้างลิงก์เอกสารไม่สำเร็จ");
        }
        auditLogService.recordOrganizerAction(admin, request.getId(), request.getCode(),
                AuditLogService.OrganizerAction.ORGANIZER_DOCUMENT_VIEW, "type " + document.getType().name());
        return new DocumentUrlResponse(url, LocalDateTime.now(BackendApplication.TIME_ZONE).plusMinutes(minutes));
    }
}
