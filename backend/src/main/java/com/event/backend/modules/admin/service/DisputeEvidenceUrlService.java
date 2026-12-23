package com.event.backend.modules.admin.service;

import java.time.Clock;
import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.DocumentUrlResponse;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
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
public class DisputeEvidenceUrlService {

    private final TransactionCaseRepository transactionCaseRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final MinioClient presignMinioClient;
    private final StorageProperties storageProperties;
    private final Clock clock;

    // เขียน constructor เองเพราะต้องเลือก client ตัวที่ชี้ public endpoint (@Primary เป็นอีกตัว)
    public DisputeEvidenceUrlService(TransactionCaseRepository transactionCaseRepository,
                                     UserAccountRepository userAccountRepository,
                                     AuditLogService auditLogService,
                                     @Qualifier("presignMinioClient") MinioClient presignMinioClient,
                                     StorageProperties storageProperties,
                                   Clock clock) {
        this.transactionCaseRepository = transactionCaseRepository;
        this.userAccountRepository = userAccountRepository;
        this.auditLogService = auditLogService;
        this.presignMinioClient = presignMinioClient;
        this.storageProperties = storageProperties;
        this.clock = clock;
    }

    /** ออก URL อายุสั้นสำหรับเปิดสลิป และบันทึก audit_log เพราะมีข้อมูลการเงินส่วนบุคคล */
    @Transactional
    public DocumentUrlResponse issue(UUID adminId, UUID caseId) {
        TransactionCase found = transactionCaseRepository.findById(caseId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบข้อพิพาท"));
        if (found.getEvidenceKey() == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "ข้อพิพาทนี้ยังไม่มีสลิป");
        }
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        int expiryMinute = storageProperties.presignExpiryMinutes();
        String url;
        try {
            url = presignMinioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Http.Method.GET)
                    .bucket(storageProperties.bucketName())
                    .object(found.getEvidenceKey())
                    .expiry(expiryMinute, TimeUnit.MINUTES)
                    .build());
        } catch (MinioException failure) {
            log.error("Could not sign URL for dispute {}", found.getId(), failure);
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "สร้างลิงก์เอกสารไม่สำเร็จ");
        }
        auditLogService.recordDisputeAction(admin, found.getId(), found.getCode(),
                AuditLogService.DisputeAction.DISPUTE_EVIDENCE_VIEW, found.getEvidenceKey());
        return new DocumentUrlResponse(url,
                LocalDateTime.now(clock).plusMinutes(expiryMinute));
    }
}
