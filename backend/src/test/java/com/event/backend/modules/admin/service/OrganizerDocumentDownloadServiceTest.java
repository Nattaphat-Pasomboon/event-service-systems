package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrganizerDocumentDownloadServiceTest {

    private final OrganizerRequestRepository organizerRequestRepository = mock(OrganizerRequestRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final EncryptedFileStore encryptedFileStore = mock(EncryptedFileStore.class);
    private boolean inTransaction;
    private final TransactionOperations transaction = new TransactionOperations() {
        @Override
        public <T> T execute(TransactionCallback<T> action) {
            inTransaction = true;
            try {
                return action.doInTransaction(new SimpleTransactionStatus());
            } finally {
                inTransaction = false;
            }
        }
    };
    private final OrganizerDocumentDownloadService service = new OrganizerDocumentDownloadService(
            organizerRequestRepository, userAccountRepository, auditLogService, encryptedFileStore, transaction);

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
        document.setFileKey("organizer/a/1.pdf");
        request.getDocumentList().add(document);
        when(organizerRequestRepository.findById(request.getId())).thenReturn(Optional.of(request));
        when(userAccountRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
    }

    @Test
    void downloadReturnsDecryptedFileAndAudits() {
        byte[] content = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
        when(encryptedFileStore.get("organizer/a/1.pdf")).thenReturn(content);

        OrganizerDocumentDownloadService.DocumentFile file =
                service.download(admin.getId(), request.getId(), document.getId());

        assertThat(file.name()).isEqualTo("ORG-0012-ID_CARD.pdf");
        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(file.content()).isEqualTo(content);
        verify(auditLogService).recordOrganizerAction(admin, request.getId(), "ORG-0012",
                AuditLogService.OrganizerAction.ORGANIZER_DOCUMENT_VIEW, "type ID_CARD");
    }

    /** audit_log เป็น MANDATORY ส่วนการอ่านไฟล์ต้องไม่ถือ connection ค้างไว้ */
    @Test
    void downloadReadsTheFileOutsideAndAuditsInsideATransaction() {
        when(encryptedFileStore.get("organizer/a/1.pdf")).thenAnswer(invocation -> {
            assertThat(inTransaction).isFalse();
            return "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
        });
        doAnswer(invocation -> {
            assertThat(inTransaction).isTrue();
            return null;
        }).when(auditLogService).recordOrganizerAction(any(), any(), any(), any(), any());

        service.download(admin.getId(), request.getId(), document.getId());

        verify(auditLogService).recordOrganizerAction(any(), any(), any(), any(), any());
    }

    @Test
    void downloadRejectsUnknownRequest() {
        assertRejected(() -> service.download(admin.getId(), UUID.randomUUID(), document.getId()),
                HttpStatus.NOT_FOUND, "ไม่พบคำขอ");
        verifyNoInteractions(encryptedFileStore, auditLogService);
    }

    @Test
    void downloadRejectsDocumentOfAnotherRequest() {
        assertRejected(() -> service.download(admin.getId(), request.getId(), UUID.randomUUID()),
                HttpStatus.NOT_FOUND, "ไม่พบเอกสารของคำขอนี้");
        verifyNoInteractions(encryptedFileStore, auditLogService);
    }

    @Test
    void downloadDoesNotAuditWhenTheFileCannotBeOpened() {
        when(encryptedFileStore.get("organizer/a/1.pdf"))
                .thenThrow(new BusinessException(HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ"));

        assertRejected(() -> service.download(admin.getId(), request.getId(), document.getId()),
                HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ");
        verifyNoInteractions(auditLogService);
    }

    private static void assertRejected(ThrowingCallable call, HttpStatus status, String message) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status))
                .hasMessage(message);
    }
}
