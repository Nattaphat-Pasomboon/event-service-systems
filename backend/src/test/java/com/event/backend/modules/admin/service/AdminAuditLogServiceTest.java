package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AuditLogEntry;
import com.event.backend.modules.admin.dto.AuditLogPage;
import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.audit.repository.AuditLogRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class AdminAuditLogServiceTest {

    private final AuditLogRepository auditLogRepository = mock(AuditLogRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AdminAuditLogService service = new AdminAuditLogService(auditLogRepository, userAccountRepository);

    @Test
    void passesFilterToQueryForAdminActionOnly() {
        when(auditLogRepository.search(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.list("  Som_Chai ", " dispute_resolve ", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), 1, 50);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(auditLogRepository).search(eq(UserAccount.Role.ADMIN), eq("%som!_chai%"), eq("DISPUTE_RESOLVE"),
                eq(LocalDateTime.of(2026, 12, 1, 0, 0)), eq(LocalDateTime.of(2026, 12, 4, 0, 0)),
                pageable.capture());
        assertThat(pageable.getValue())
                .isEqualTo(PageRequest.of(1, 50, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
    }

    @Test
    void blankFilterMeansNoFilter() {
        when(auditLogRepository.search(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.list("   ", "", null, null, 0, 20);

        verify(auditLogRepository).search(eq(UserAccount.Role.ADMIN), isNull(), isNull(), any(), any(), any());
    }

    @Test
    void showsEmailForUserTargetAndCodeForOtherTarget() {
        UserAccount admin = account("admin@example.com");
        UserAccount vendor = account("vendor@example.com");
        AuditLog suspend = log(admin, "ACCOUNT_SUSPEND", "USER_ACCOUNT", vendor.getId(), null);
        AuditLog approve = log(admin, "EVENT_APPROVE", "EVENT", UUID.randomUUID(), "EV-0001");
        when(auditLogRepository.search(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(suspend, approve)));
        when(userAccountRepository.findAllById(List.of(vendor.getId()))).thenReturn(List.of(vendor));

        AuditLogPage page = service.list(null, null, null, null, 0, 20);

        assertThat(page.itemList()).extracting(AuditLogEntry::targetCode)
                .containsExactly("vendor@example.com", "EV-0001");
        assertThat(page.itemList().getFirst().actor().email()).isEqualTo("admin@example.com");
    }

    @Test
    void rejectsUnknownActionBadRangeAndBadPage() {
        assertRejected(() -> service.list(null, "DELETE_ALL", null, null, 0, 20), "action ต้องเป็น ACCOUNT_REGISTER");
        assertRejected(() -> service.list(null, null, LocalDate.of(2026, 2, 2), LocalDate.of(2026, 2, 1), 0, 20),
                "from ต้องไม่อยู่หลัง to");
        assertRejected(() -> service.list(null, null, null, null, 0, 101), "page ต้องไม่ติดลบ");
        verifyNoInteractions(auditLogRepository);
    }

    private static void assertRejected(Runnable action, String messageStart) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class).hasMessageStartingWith(messageStart);
    }

    private static UserAccount account(String email) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setEmail(email);
        account.setDisplayName(email);
        return account;
    }

    private static AuditLog log(UserAccount actor, String action, String targetType, UUID targetId, String code) {
        AuditLog log = new AuditLog();
        log.setActor(actor);
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setTargetCode(code);
        log.setCreatedAt(LocalDateTime.now());
        return log;
    }
}
