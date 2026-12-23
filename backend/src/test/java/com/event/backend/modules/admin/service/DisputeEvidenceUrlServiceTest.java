package com.event.backend.modules.admin.service;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.errors.MinioException;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DisputeEvidenceUrlServiceTest {

    private final TransactionCaseRepository caseRepository = mock(TransactionCaseRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final MinioClient minioClient = mock(MinioClient.class);
    private final StorageProperties storageProperties = mock(StorageProperties.class);
    private final DisputeEvidenceUrlService service = new DisputeEvidenceUrlService(
            caseRepository, userAccountRepository, auditLogService, minioClient, storageProperties, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UUID adminId = UUID.randomUUID();
    private final TransactionCase dispute = new TransactionCase();

    @Test
    void issuesUrlAndRecordsView() throws Exception {
        UserAccount admin = new UserAccount();
        dispute.setId(UUID.randomUUID());
        dispute.setCode("TX-0001");
        dispute.setEvidenceKey("refund-slip/x.pdf");
        when(caseRepository.findById(dispute.getId())).thenReturn(Optional.of(dispute));
        when(userAccountRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(storageProperties.bucketName()).thenReturn("event");
        when(storageProperties.presignExpiryMinutes()).thenReturn(5);
        when(minioClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class))).thenReturn("http://signed");

        assertThat(service.issue(adminId, dispute.getId()).url()).isEqualTo("http://signed");
        verify(auditLogService).recordDisputeAction(admin, dispute.getId(), "TX-0001",
                AuditLogService.DisputeAction.DISPUTE_EVIDENCE_VIEW, "refund-slip/x.pdf");
    }

    @Test
    void signingFailureRecordsNoView() throws Exception {
        dispute.setId(UUID.randomUUID());
        dispute.setEvidenceKey("refund-slip/x.pdf");
        when(caseRepository.findById(dispute.getId())).thenReturn(Optional.of(dispute));
        when(userAccountRepository.findById(adminId)).thenReturn(Optional.of(new UserAccount()));
        when(storageProperties.bucketName()).thenReturn("event");
        when(storageProperties.presignExpiryMinutes()).thenReturn(5);
        when(minioClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
                .thenThrow(mock(MinioException.class));

        assertThatThrownBy(() -> service.issue(adminId, dispute.getId()))
                .isInstanceOf(BusinessException.class).hasMessage("สร้างลิงก์เอกสารไม่สำเร็จ");
        verifyNoInteractions(auditLogService);
    }

    @Test
    void disputeWithoutSlipIsNotFound() {
        dispute.setId(UUID.randomUUID());
        when(caseRepository.findById(dispute.getId())).thenReturn(Optional.of(dispute));

        assertThatThrownBy(() -> service.issue(adminId, dispute.getId()))
                .isInstanceOf(BusinessException.class).hasMessage("ข้อพิพาทนี้ยังไม่มีสลิป");
        verifyNoInteractions(minioClient, auditLogService);
    }
}
