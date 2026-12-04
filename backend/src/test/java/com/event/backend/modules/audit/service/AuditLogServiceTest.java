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
    private final AuditLogService auditLogService = new AuditLogService(auditLogRepository);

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
