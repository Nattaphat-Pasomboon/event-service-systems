package com.event.backend.modules.admin.service;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AppealAttachmentUrlServiceTest {

    private final AppealRepository appealRepository = mock(AppealRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final MinioClient minioClient = mock(MinioClient.class);
    private final StorageProperties storageProperties = mock(StorageProperties.class);
    private final AppealAttachmentUrlService service = new AppealAttachmentUrlService(
            appealRepository, userAccountRepository, auditLogService, minioClient, storageProperties, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UUID adminId = UUID.randomUUID();
    private final Appeal appeal = new Appeal();

    @Test
    void issuesUrlAndRecordsView() throws Exception {
        UserAccount admin = new UserAccount();
        appeal.setId(UUID.randomUUID());
        appeal.setCode("AP-0001");
        appeal.setFileKey("appeal/AP-0001.pdf");
        when(appealRepository.findById(appeal.getId())).thenReturn(Optional.of(appeal));
        when(userAccountRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(storageProperties.bucketName()).thenReturn("event");
        when(storageProperties.presignExpiryMinutes()).thenReturn(15);
        when(minioClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class))).thenReturn("http://signed");

        assertThat(service.issue(adminId, appeal.getId()).url()).isEqualTo("http://signed");
        verify(auditLogService).recordAppealAction(admin, appeal.getId(), "AP-0001",
                AuditLogService.AppealAction.APPEAL_ATTACHMENT_VIEW, null);
    }

    @Test
    void appealWithoutAttachmentIsNotFound() {
        appeal.setId(UUID.randomUUID());
        when(appealRepository.findById(appeal.getId())).thenReturn(Optional.of(appeal));

        assertThatThrownBy(() -> service.issue(adminId, appeal.getId()))
                .hasMessage("คำอุทธรณ์นี้ไม่มีเอกสารแนบ")
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(minioClient, auditLogService);
    }
}
