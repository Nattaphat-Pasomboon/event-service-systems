package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.entity.AppealAttachment;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionOperations;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AppealAttachmentDownloadServiceTest {

    private final AppealRepository appealRepository = mock(AppealRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final EncryptedFileStore store = mock(EncryptedFileStore.class);
    private final AppealAttachmentDownloadService service = new AppealAttachmentDownloadService(appealRepository,
            userAccountRepository, auditLogService, store, TransactionOperations.withoutTransaction());

    private final UserAccount admin = new UserAccount();
    private final Appeal appeal = new Appeal();
    private final AppealAttachment attachment = new AppealAttachment();

    @BeforeEach
    void givenAppealWithEvidence() {
        admin.setId(UUID.randomUUID());
        appeal.setId(UUID.randomUUID());
        appeal.setCode("AP-0007");
        attachment.setId(UUID.randomUUID());
        attachment.setFileKey("appeal/u/1.pdf");
        appeal.getAttachmentList().add(attachment);
        when(appealRepository.findById(appeal.getId())).thenReturn(Optional.of(appeal));
        when(userAccountRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
    }

    @Test
    void decryptsTheFileAndWritesAnAuditEntry() {
        when(store.get("appeal/u/1.pdf")).thenReturn(new byte[]{'%', 'P', 'D', 'F', '-', '1'});

        var file = service.download(admin.getId(), appeal.getId(), attachment.getId());

        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(file.name()).startsWith("AP-0007-").endsWith(".pdf");
        verify(auditLogService).recordAppealAction(eq(admin), eq(appeal.getId()), eq("AP-0007"),
                eq(AuditLogService.AppealAction.APPEAL_ATTACHMENT_VIEW), any());
    }

    @Test
    void attachmentOfAnotherAppealIsNotFound() {
        assertThatThrownBy(() -> service.download(admin.getId(), appeal.getId(), UUID.randomUUID()))
                .isInstanceOfSatisfying(BusinessException.class,
                        failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(store, never()).get(any());
        verify(auditLogService, never()).recordAppealAction(any(), any(), any(), any(), any());
    }

    @Test
    void unknownFileContentIsABadGatewayAndIsNotAudited() {
        when(store.get("appeal/u/1.pdf")).thenReturn(new byte[]{1, 2, 3});

        assertThatThrownBy(() -> service.download(admin.getId(), appeal.getId(), attachment.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(auditLogService, never()).recordAppealAction(any(), any(), any(), any(), any());
    }
}
