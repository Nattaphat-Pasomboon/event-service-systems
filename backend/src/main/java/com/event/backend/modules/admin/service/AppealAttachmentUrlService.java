package com.event.backend.modules.admin.service;

import java.time.Clock;
import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.DocumentUrlResponse;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.repository.AppealRepository;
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
public class AppealAttachmentUrlService {

    private final AppealRepository appealRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final MinioClient presignMinioClient;
    private final StorageProperties storageProperties;
    private final Clock clock;

    // เขียน constructor เองเพราะต้องเลือก client ตัวที่ชี้ public endpoint (@Primary เป็นอีกตัว)
    public AppealAttachmentUrlService(AppealRepository appealRepository,
                                      UserAccountRepository userAccountRepository,
                                      AuditLogService auditLogService,
                                      @Qualifier("presignMinioClient") MinioClient presignMinioClient,
                                      StorageProperties storageProperties,
                                   Clock clock) {
        this.appealRepository = appealRepository;
        this.userAccountRepository = userAccountRepository;
        this.auditLogService = auditLogService;
        this.presignMinioClient = presignMinioClient;
        this.storageProperties = storageProperties;
        this.clock = clock;
    }

    /** ออก URL อายุสั้นสำหรับเปิดเอกสารแนบ และบันทึก audit_log เพราะอาจมีข้อมูลส่วนบุคคล */
    @Transactional
    public DocumentUrlResponse issue(UUID adminId, UUID appealId) {
        Appeal appeal = appealRepository.findById(appealId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำอุทธรณ์"));
        if (appeal.getFileKey() == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "คำอุทธรณ์นี้ไม่มีเอกสารแนบ");
        }
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        int minutes = storageProperties.presignExpiryMinutes();
        String url;
        try {
            url = presignMinioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Http.Method.GET)
                    .bucket(storageProperties.bucketName())
                    .object(appeal.getFileKey())
                    .expiry(minutes, TimeUnit.MINUTES)
                    .build());
        } catch (MinioException failure) {
            log.error("Could not sign URL for appeal {}", appeal.getId(), failure);
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "สร้างลิงก์เอกสารไม่สำเร็จ");
        }
        auditLogService.recordAppealAction(admin, appeal.getId(), appeal.getCode(),
                AuditLogService.AppealAction.APPEAL_ATTACHMENT_VIEW, null);
        return new DocumentUrlResponse(url, LocalDateTime.now(clock).plusMinutes(minutes));
    }
}
