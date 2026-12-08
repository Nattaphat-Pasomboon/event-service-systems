package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.UserHistory;
import com.event.backend.modules.admin.dto.UserPage;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.audit.repository.AuditLogRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminUserServiceTest {

    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogRepository auditLogRepository = mock(AuditLogRepository.class);
    private final AccountSuspensionRepository accountSuspensionRepository = mock(AccountSuspensionRepository.class);
    private final AdminUserService service = new AdminUserService(userAccountRepository, auditLogRepository,
            accountSuspensionRepository);

    @Test
    void listWithoutFiltersSearchesEverythingNewestFirst() {
        when(userAccountRepository.search(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        service.list(null, null, "  ", null, 0, 20);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(userAccountRepository).search(eq(null), eq(null), eq(null), eq(null), pageable.capture());
        assertThat(pageable.getValue().getSort())
                .containsExactly(Sort.Order.desc("createdAt"), Sort.Order.asc("email"));
    }

    @Test
    void listPassesFiltersAndLowercasedEscapedPattern() {
        when(userAccountRepository.search(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(account("สมชาย", "a@example.com")), PageRequest.of(0, 20), 1));

        UserPage page = service.list("  50%_Off!X ", "organizer", "Active", "approved", 0, 20);

        verify(userAccountRepository).search(eq(UserAccount.Role.ORGANIZER), eq(UserAccount.Status.ACTIVE),
                eq(UserAccount.OrganizerStatus.APPROVED), eq("%50!%!_off!!x%"), any());
        assertThat(page.totalElement()).isEqualTo(1);
        assertThat(page.itemList().getFirst().displayName()).isEqualTo("สมชาย");
        assertThat(page.itemList().getFirst().email()).isEqualTo("a@example.com");
        assertThat(page.itemList().getFirst().role()).isEqualTo(UserAccount.Role.VENDOR);
        assertThat(page.itemList().getFirst().status()).isEqualTo(UserAccount.Status.ACTIVE);
    }

    @Test
    void listRejectsUnknownRoleOrStatus() {
        assertThatThrownBy(() -> service.list(null, "BOSS", null, null, 0, 20))
                .isInstanceOf(BusinessException.class).hasMessageContaining("role ต้องเป็น ADMIN, ORGANIZER, VENDOR");
        assertThatThrownBy(() -> service.list(null, null, "GONE", null, 0, 20))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("status ต้องเป็น ACTIVE, SUSPENDED, BANNED");
        verifyNoInteractions(userAccountRepository);
    }

    @Test
    void listRejectsBadPagingAndTooLongQuery() {
        assertThatThrownBy(() -> service.list(null, null, null, null, -1, 20)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.list(null, null, null, null, 0, 0)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.list(null, null, null, null, 0, 101)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.list(null, null, null, null, Integer.MAX_VALUE, 100))
                .hasMessage("page มีค่ามากเกินไป");
        assertThatThrownBy(() -> service.list("x".repeat(101), null, null, null, 0, 20))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(userAccountRepository);
    }

    @Test
    void historyMergesAuditAndSuspensionNewestFirst() {
        UserAccount user = account("สมชาย", "a@example.com");
        UserAccount admin = account("แอดมิน", "admin@example.com");
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(auditLogRepository.findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(eq("USER_ACCOUNT"),
                eq(user.getId()), any())).thenReturn(List.of(
                audit(user, "ACCOUNT_LOGIN", LocalDateTime.of(2026, 12, 5, 9, 0)),
                audit(user, "ACCOUNT_REGISTER", LocalDateTime.of(2026, 12, 1, 9, 0))));
        AccountSuspension suspension = new AccountSuspension();
        suspension.setType(AccountSuspension.Type.TEMPORARY);
        suspension.setReason("ทดสอบ");
        suspension.setSuspendedBy(admin);
        suspension.setSuspendedAt(LocalDateTime.of(2026, 12, 3, 9, 0));
        suspension.setLiftedBy(admin);
        suspension.setLiftedAt(LocalDateTime.of(2026, 12, 4, 9, 0));
        when(accountSuspensionRepository.findByUser_IdOrderBySuspendedAtDesc(user.getId()))
                .thenReturn(List.of(suspension));

        UserHistory history = service.history(user.getId());

        assertThat(history.user().email()).isEqualTo("a@example.com");
        assertThat(history.itemList()).extracting(UserHistory.Item::type, UserHistory.Item::action)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("AUDIT", "ACCOUNT_LOGIN"),
                        org.assertj.core.groups.Tuple.tuple("LIFTED", "TEMPORARY"),
                        org.assertj.core.groups.Tuple.tuple("SUSPENDED", "TEMPORARY"),
                        org.assertj.core.groups.Tuple.tuple("AUDIT", "ACCOUNT_REGISTER"));
        assertThat(history.itemList().get(2).detail()).isEqualTo("ทดสอบ");
        assertThat(history.itemList().get(2).actorName()).isEqualTo("แอดมิน");
    }

    @Test
    void listRejectsUnknownOrganizerStatus() {
        assertThatThrownBy(() -> service.list(null, null, null, "MAYBE", 0, 20))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("organizerStatus ต้องเป็น PENDING, APPROVED, REJECTED");
        verifyNoInteractions(userAccountRepository);
    }

    @Test
    void historyFlagsTruncationWhenMoreAuditEntriesExistThanLimit() {
        UserAccount user = account("สมชาย", "a@example.com");
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        List<AuditLog> logs = new java.util.ArrayList<>();
        for (int i = 0; i <= AdminUserService.HISTORY_LIMIT; i++) {
            logs.add(audit(user, "ACCOUNT_LOGIN", LocalDateTime.of(2026, 12, 5, 9, 0).minusMinutes(i)));
        }
        when(auditLogRepository.findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(any(), any(), any()))
                .thenReturn(logs);

        UserHistory history = service.history(user.getId());

        assertThat(history.truncated()).isTrue();
        assertThat(history.itemList()).hasSize(AdminUserService.HISTORY_LIMIT);
    }

    @Test
    void historyIsNotTruncatedWhenWithinLimit() {
        UserAccount user = account("สมชาย", "a@example.com");
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(auditLogRepository.findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(any(), any(), any()))
                .thenReturn(List.of(audit(user, "ACCOUNT_REGISTER", LocalDateTime.of(2026, 12, 1, 9, 0))));

        assertThat(service.history(user.getId()).truncated()).isFalse();
    }

    @Test
    void historyLimitsAuditEntries() {
        UserAccount user = account("สมชาย", "a@example.com");
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(auditLogRepository.findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(any(), any(), any()))
                .thenReturn(List.of());

        service.history(user.getId());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(auditLogRepository).findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(eq("USER_ACCOUNT"),
                eq(user.getId()), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(AdminUserService.HISTORY_LIMIT + 1);
    }

    @Test
    void historyShowsSuspensionOnceNotAlsoAsAuditEntry() {
        UserAccount user = account("สมชาย", "a@example.com");
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        LocalDateTime at = LocalDateTime.of(2026, 12, 1, 9, 0);
        when(auditLogRepository.findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(any(), any(), any()))
                .thenReturn(List.of(audit(user, "ACCOUNT_REACTIVATE", at), audit(user, "ACCOUNT_SUSPEND", at),
                        audit(user, "ACCOUNT_REGISTER", at)));

        assertThat(service.history(user.getId()).itemList())
                .extracting(UserHistory.Item::action).containsExactly("ACCOUNT_REGISTER");
    }

    @Test
    void historyDoesNotShowLiftWhenTemporaryBecomesPermanent() {
        UserAccount user = account("สมชาย", "a@example.com");
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(auditLogRepository.findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(any(), any(), any()))
                .thenReturn(List.of());
        LocalDateTime first = LocalDateTime.of(2026, 12, 1, 9, 0);
        LocalDateTime escalated = LocalDateTime.of(2026, 12, 3, 9, 0);
        AccountSuspension permanent = suspension(user, AccountSuspension.Type.PERMANENT, escalated);
        AccountSuspension temporary = suspension(user, AccountSuspension.Type.TEMPORARY, first);
        temporary.setLiftedAt(escalated);
        temporary.setLiftedBy(user);
        when(accountSuspensionRepository.findByUser_IdOrderBySuspendedAtDesc(user.getId()))
                .thenReturn(List.of(permanent, temporary));

        assertThat(service.history(user.getId()).itemList())
                .extracting(UserHistory.Item::type, UserHistory.Item::action)
                .containsExactly(tuple("SUSPENDED", "PERMANENT"), tuple("SUSPENDED", "TEMPORARY"));
    }

    private static AccountSuspension suspension(UserAccount user, AccountSuspension.Type type, LocalDateTime at) {
        AccountSuspension suspension = new AccountSuspension();
        suspension.setUser(user);
        suspension.setSuspendedBy(user);
        suspension.setType(type);
        suspension.setReason("x");
        suspension.setSuspendedAt(at);
        return suspension;
    }

    @Test
    void historyThrowsNotFoundForUnknownUser() {
        UUID id = UUID.randomUUID();
        when(userAccountRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.history(id))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private static UserAccount account(String name, String email) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setDisplayName(name);
        account.setEmail(email);
        account.setRole(UserAccount.Role.VENDOR);
        account.setStatus(UserAccount.Status.ACTIVE);
        return account;
    }

    private static AuditLog audit(UserAccount actor, String action, LocalDateTime at) {
        AuditLog log = new AuditLog();
        log.setActor(actor);
        log.setAction(action);
        log.setCreatedAt(at);
        return log;
    }
}
