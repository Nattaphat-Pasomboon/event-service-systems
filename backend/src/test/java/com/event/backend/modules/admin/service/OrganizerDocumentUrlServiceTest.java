package com.event.backend.modules.admin.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrganizerDocumentUrlServiceTest {

    private final OrganizerRequestRepository organizerRequestRepository = mock(OrganizerRequestRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final MinioClient presignMinioClient = mock(MinioClient.class);
    private final OrganizerDocumentUrlService service = new OrganizerDocumentUrlService(organizerRequestRepository,
            userAccountRepository, auditLogService, presignMinioClient,
            new StorageProperties("http://minio:9000", "http://localhost:9000", "key", "secret", "event-bucket", 5));

    private final UserAccount admin = new UserAccount();
    private final OrganizerRequest request = new OrganizerRequest();
    private final OrganizerDocument document = new OrganizerDocument();

    @BeforeEach
    void givenRequestWithDocument() {
        admin.setId(UUID.randomUUID());
        request.setId(UUID.randomUUID());
        request.setCode("ORG-0012");
        document.setId(UUID.randomUUID());
        document.setType(OrganizerDocument.Type.ID_CARD);
        document.setFileKey("organizer/a/ID_CARD/file-1");
        request.getDocumentList().add(document);
        when(organizerRequestRepository.findById(request.getId())).thenReturn(Optional.of(request));
        when(userAccountRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
    }

    @Test
    void issueSignsGetUrlForTheDocumentFileAndAudits() throws Exception {
        when(presignMinioClient.getPresignedObjectUrl(any())).thenReturn("http://localhost:9000/signed");

        DocumentUrlResponse response = service.issue(admin.getId(), request.getId(), document.getId());

        ArgumentCaptor<GetPresignedObjectUrlArgs> args = ArgumentCaptor.forClass(GetPresignedObjectUrlArgs.class);
        verify(presignMinioClient).getPresignedObjectUrl(args.capture());
        assertThat(args.getValue().method()).isEqualTo(Http.Method.GET);
        assertThat(args.getValue().bucket()).isEqualTo("event-bucket");
        assertThat(args.getValue().object()).isEqualTo("organizer/a/ID_CARD/file-1");
        assertThat(args.getValue().expiry()).isEqualTo(5 * 60);
        assertThat(response.url()).isEqualTo("http://localhost:9000/signed");
        assertThat(response.expiresAt()).isCloseTo(
                LocalDateTime.now(ZoneId.of("Asia/Bangkok")).plusMinutes(5), within(1, ChronoUnit.MINUTES));
        verify(auditLogService).recordOrganizerAction(admin, request.getId(), "ORG-0012",
                AuditLogService.OrganizerAction.ORGANIZER_DOCUMENT_VIEW, "type ID_CARD");
    }

    @Test
    void issueRejectsUnknownRequest() {
        assertRejected(() -> service.issue(admin.getId(), UUID.randomUUID(), document.getId()),
                HttpStatus.NOT_FOUND, "ไม่พบคำขอ");
        verifyNoInteractions(presignMinioClient, auditLogService);
    }

    @Test
    void issueRejectsDocumentOfAnotherRequest() {
        assertRejected(() -> service.issue(admin.getId(), request.getId(), UUID.randomUUID()),
                HttpStatus.NOT_FOUND, "ไม่พบเอกสารของคำขอนี้");
        verifyNoInteractions(presignMinioClient, auditLogService);
    }

    @Test
    void issueReportsSigningFailureWithoutAudit() throws Exception {
        when(presignMinioClient.getPresignedObjectUrl(any())).thenThrow(new MinioException("down"));

        assertRejected(() -> service.issue(admin.getId(), request.getId(), document.getId()),
                HttpStatus.BAD_GATEWAY, "สร้างลิงก์เอกสารไม่สำเร็จ");
        verifyNoInteractions(auditLogService);
    }

    private static void assertRejected(org.assertj.core.api.ThrowableAssert.ThrowingCallable call,
                                       HttpStatus status, String message) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status))
                .hasMessage(message);
    }
}
