package com.event.backend.modules.refund.service;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.MinioException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RefundSlipServiceTest {

    private final TransactionCaseRepository caseRepository = mock(TransactionCaseRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final MinioClient minioClient = mock(MinioClient.class);
    private final StorageProperties storageProperties = mock(StorageProperties.class);
    private final RefundSlipService service = new RefundSlipService(
            caseRepository, userAccountRepository, auditLogService, minioClient, storageProperties, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UserAccount organizer = new UserAccount();
    private final TransactionCase dispute = new TransactionCase();

    @BeforeEach
    void givenDispute() {
        organizer.setId(UUID.randomUUID());
        dispute.setId(UUID.randomUUID());
        dispute.setCode("TX-0001");
        dispute.setOrganizer(organizer);
        when(caseRepository.findByIdForUpdate(dispute.getId())).thenReturn(Optional.of(dispute));
        when(userAccountRepository.findById(organizer.getId())).thenReturn(Optional.of(organizer));
        when(storageProperties.bucketName()).thenReturn("event");
    }

    @Test
    void storesSlipByContentAndRecordsIt() throws Exception {
        // ชื่อและ Content-Type บอกว่าเป็นรูป แต่เนื้อไฟล์เป็น PDF ต้องยึดเนื้อไฟล์
        service.upload(organizer.getId(), dispute.getId(), file("slip.png", "image/png", "%PDF-1.7 test"));

        ArgumentCaptor<PutObjectArgs> stored = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minioClient).putObject(stored.capture());
        assertThat(stored.getValue().object()).startsWith("refund-slip/" + dispute.getId()).endsWith(".pdf");
        assertThat(dispute.getEvidenceKey()).isEqualTo(stored.getValue().object());
        assertThat(dispute.getNoteList()).singleElement()
                .satisfies(note -> assertThat(note.getAuthor()).isSameAs(organizer));
        verify(auditLogService).recordDisputeAction(organizer, dispute.getId(), "TX-0001",
                AuditLogService.DisputeAction.DISPUTE_SLIP_UPLOAD, dispute.getEvidenceKey());
    }

    @Test
    void storageFailureLeavesDisputeUnchanged() throws Exception {
        when(minioClient.putObject(any(PutObjectArgs.class))).thenThrow(mock(MinioException.class));

        assertError(HttpStatus.BAD_GATEWAY, "บันทึกไฟล์ไม่สำเร็จ",
                () -> service.upload(organizer.getId(), dispute.getId(), pdf()));
        assertThat(dispute.getEvidenceKey()).isNull();
        assertThat(dispute.getNoteList()).isEmpty();
        verifyNoInteractions(auditLogService);
    }

    /** ใช้ client จริงชี้ port ที่ปิดอยู่ เพราะชนิด exception ตอนต่อไม่ได้ขึ้นกับ SDK ซึ่ง mock ยืนยันไม่ได้ */
    @Test
    void unreachableStorageIsReportedAsBadGateway() {
        MinioClient unreachable = MinioClient.builder()
                .endpoint("http://localhost:1")
                .credentials("test-access-key", "test-secret-key")
                .build();
        RefundSlipService offline = new RefundSlipService(
                caseRepository, userAccountRepository, auditLogService, unreachable, storageProperties, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

        assertError(HttpStatus.BAD_GATEWAY, "บันทึกไฟล์ไม่สำเร็จ",
                () -> offline.upload(organizer.getId(), dispute.getId(), pdf()));
        assertThat(dispute.getEvidenceKey()).isNull();
        verifyNoInteractions(auditLogService);
    }

    @Test
    void otherUserSeesNoDispute() {
        assertError(HttpStatus.NOT_FOUND, "ไม่พบข้อพิพาท",
                () -> service.upload(UUID.randomUUID(), dispute.getId(), pdf()));
        verifyNoInteractions(minioClient, auditLogService);
    }

    @Test
    void closedDisputeRefusesNewSlip() {
        dispute.setStatus(TransactionCase.Status.RESOLVED);

        assertError(HttpStatus.CONFLICT, "ข้อพิพาทนี้ปิดแล้ว",
                () -> service.upload(organizer.getId(), dispute.getId(), pdf()));
        verifyNoInteractions(minioClient, auditLogService);
    }

    @Test
    void rejectsEmptyOversizedAndUnknownFile() {
        assertError(HttpStatus.BAD_REQUEST, "ต้องแนบไฟล์สลิป",
                () -> service.upload(organizer.getId(), dispute.getId(), file("a.pdf", "application/pdf", "")));
        assertError(HttpStatus.BAD_REQUEST, "ไฟล์ต้องมีขนาดไม่เกิน 5 MB",
                () -> service.upload(organizer.getId(), dispute.getId(),
                        new MockMultipartFile("file", new byte[5 * 1024 * 1024 + 1])));
        assertError(HttpStatus.BAD_REQUEST, "รับเฉพาะไฟล์ JPG, PNG หรือ PDF",
                () -> service.upload(organizer.getId(), dispute.getId(),
                        file("a.pdf", "application/pdf", "<html></html>")));
        verifyNoInteractions(minioClient, auditLogService);
    }

    private static MockMultipartFile pdf() {
        return file("slip.pdf", "application/pdf", "%PDF-1.7 test");
    }

    private static MockMultipartFile file(String name, String contentType, String content) {
        return new MockMultipartFile("file", name, contentType, content.getBytes(StandardCharsets.UTF_8));
    }

    private static void assertError(HttpStatus expected, String message, Runnable action) {
        assertThatThrownBy(action::run).hasMessage(message).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(expected));
    }
}
