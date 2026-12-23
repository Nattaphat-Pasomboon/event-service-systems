package com.event.backend.modules.audit.service;

import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.audit.repository.AuditLogRepository;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AuditLogServiceTest {

    private final AuditLogRepository auditLogRepository = mock(AuditLogRepository.class);
    private final AuditLogService auditLogService = new AuditLogService(auditLogRepository, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    @Test
    void recordOrganizerActionSavesRequestCodeAndDetail() {
        UserAccount admin = new UserAccount();
        UUID requestId = UUID.randomUUID();

        auditLogService.recordOrganizerAction(admin, requestId, "ORG-0012",
                AuditLogService.OrganizerAction.ORGANIZER_DOCUMENT_VIEW, "type ID_CARD");

        ArgumentCaptor<AuditLog> log = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(log.capture());
        assertThat(log.getValue().getActor()).isSameAs(admin);
        assertThat(log.getValue().getAction()).isEqualTo("ORGANIZER_DOCUMENT_VIEW");
        assertThat(log.getValue().getTargetType()).isEqualTo("ORGANIZER_REQUEST");
        assertThat(log.getValue().getTargetId()).isEqualTo(requestId);
        assertThat(log.getValue().getTargetCode()).isEqualTo("ORG-0012");
        assertThat(log.getValue().getDetail()).isEqualTo("type ID_CARD");
    }

    @Test
    void recordDisputeActionTargetsTransactionCase() {
        UserAccount organizer = new UserAccount();
        UUID caseId = UUID.randomUUID();

        auditLogService.recordDisputeAction(organizer, caseId, "TX-0001",
                AuditLogService.DisputeAction.DISPUTE_SLIP_UPLOAD, "refund-slip/x.pdf");

        ArgumentCaptor<AuditLog> log = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(log.capture());
        assertThat(log.getValue().getActor()).isSameAs(organizer);
        assertThat(log.getValue().getAction()).isEqualTo("DISPUTE_SLIP_UPLOAD");
        assertThat(log.getValue().getTargetType()).isEqualTo("TRANSACTION_CASE");
        assertThat(log.getValue().getTargetId()).isEqualTo(caseId);
        assertThat(log.getValue().getTargetCode()).isEqualTo("TX-0001");
        assertThat(log.getValue().getDetail()).isEqualTo("refund-slip/x.pdf");
    }

    @Test
    void recordAccountActionSavesActorActionAndTarget() {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setRole(UserAccount.Role.VENDOR);

        auditLogService.recordAccountAction(account, AuditLogService.AccountAction.ACCOUNT_LOGIN);

        ArgumentCaptor<AuditLog> log = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(log.capture());
        assertThat(log.getValue().getActor()).isSameAs(account);
        assertThat(log.getValue().getAction()).isEqualTo("ACCOUNT_LOGIN");
        assertThat(log.getValue().getTargetType()).isEqualTo("USER_ACCOUNT");
        assertThat(log.getValue().getTargetId()).isEqualTo(account.getId());
        assertThat(log.getValue().getDetail()).isEqualTo("role VENDOR");
        assertThat(log.getValue().getCreatedAt())
                .isCloseTo(LocalDateTime.now(ZoneId.of("Asia/Bangkok")), within(1, ChronoUnit.MINUTES));
    }
}
