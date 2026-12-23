package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AccountSuspendRequest;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AccountStatusServiceTest {

    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AccountSuspensionRepository suspensionRepository = mock(AccountSuspensionRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final AccountStatusService service = new AccountStatusService(
            userAccountRepository, suspensionRepository, auditLogService, eventPublisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UserAccount admin = account(UserAccount.Role.ADMIN, UserAccount.Status.ACTIVE);
    private final UserAccount vendor = account(UserAccount.Role.VENDOR, UserAccount.Status.ACTIVE);

    @BeforeEach
    void givenAccounts() {
        when(userAccountRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(userAccountRepository.findByIdForUpdate(vendor.getId())).thenReturn(Optional.of(vendor));
    }

    @Test
    void temporarySuspensionRecordsReasonAndNotifies() {
        service.suspend(admin.getId(), vendor.getId(),
                new AccountSuspendRequest(AccountSuspension.Type.TEMPORARY, "  ผิดกติกา  "));

        ArgumentCaptor<AccountSuspension> saved = ArgumentCaptor.forClass(AccountSuspension.class);
        verify(suspensionRepository).save(saved.capture());
        assertThat(saved.getValue().getUser()).isSameAs(vendor);
        assertThat(saved.getValue().getSuspendedBy()).isSameAs(admin);
        assertThat(saved.getValue().getReason()).isEqualTo("ผิดกติกา");
        assertThat(vendor.getStatus()).isEqualTo(UserAccount.Status.SUSPENDED);
        verify(auditLogService).recordAdminAccountAction(admin, vendor.getId(),
                AuditLogService.AdminAccountAction.ACCOUNT_SUSPEND, "type TEMPORARY reason: ผิดกติกา");
        verify(eventPublisher).publishEvent(new AccountStatusChangedEvent(vendor.getEmail(),
                vendor.getDisplayName(), AccountSuspension.Type.TEMPORARY, "ผิดกติกา"));
    }

    @Test
    void reasonOfOnlyUnicodeSpacesIsRejected() {
        assertThatThrownBy(() -> service.suspend(admin.getId(), vendor.getId(),
                new AccountSuspendRequest(AccountSuspension.Type.TEMPORARY, "　　")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(vendor.getStatus()).isEqualTo(UserAccount.Status.ACTIVE);
        verify(suspensionRepository, never()).save(any());
    }

    @Test
    void permanentSuspensionBansTheAccount() {
        service.suspend(admin.getId(), vendor.getId(),
                new AccountSuspendRequest(AccountSuspension.Type.PERMANENT, "ทุจริต"));

        assertThat(vendor.getStatus()).isEqualTo(UserAccount.Status.BANNED);
    }

    @Test
    void cannotSuspendAdminOrAlreadySuspendedAccount() {
        AccountSuspendRequest request = new AccountSuspendRequest(AccountSuspension.Type.TEMPORARY, "x");
        when(userAccountRepository.findByIdForUpdate(admin.getId())).thenReturn(Optional.of(admin));
        assertConflict(() -> service.suspend(admin.getId(), admin.getId(), request));

        vendor.setStatus(UserAccount.Status.SUSPENDED);
        assertConflict(() -> service.suspend(admin.getId(), vendor.getId(), request));

        verify(suspensionRepository, never()).save(any());
        verifyNoInteractions(auditLogService, eventPublisher);
    }

    @Test
    void temporarySuspensionCanBecomePermanentDirectly() {
        vendor.setStatus(UserAccount.Status.SUSPENDED);
        AccountSuspension temporary = new AccountSuspension();
        when(suspensionRepository.findByUser_IdAndLiftedAtIsNull(vendor.getId())).thenReturn(List.of(temporary));

        service.suspend(admin.getId(), vendor.getId(),
                new AccountSuspendRequest(AccountSuspension.Type.PERMANENT, "ทุจริต"));

        assertThat(vendor.getStatus()).isEqualTo(UserAccount.Status.BANNED);
        assertThat(temporary.getLiftedAt()).isNotNull();
        ArgumentCaptor<AccountSuspension> saved = ArgumentCaptor.forClass(AccountSuspension.class);
        verify(suspensionRepository).save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(AccountSuspension.Type.PERMANENT);
    }

    @Test
    void permanentSuspensionCannotBeDowngraded() {
        vendor.setStatus(UserAccount.Status.BANNED);

        for (AccountSuspension.Type type : AccountSuspension.Type.values()) {
            assertConflict(() -> service.suspend(admin.getId(), vendor.getId(),
                    new AccountSuspendRequest(type, "x")));
        }
        verify(suspensionRepository, never()).save(any());
    }

    @Test
    void reactivateLiftsOpenSuspensionsAndNotifies() {
        vendor.setStatus(UserAccount.Status.BANNED);
        AccountSuspension open = new AccountSuspension();
        when(suspensionRepository.findByUser_IdAndLiftedAtIsNull(vendor.getId())).thenReturn(List.of(open));

        service.reactivate(admin.getId(), vendor.getId());

        assertThat(vendor.getStatus()).isEqualTo(UserAccount.Status.ACTIVE);
        assertThat(open.getLiftedBy()).isSameAs(admin);
        assertThat(open.getLiftedAt()).isNotNull();
        verify(auditLogService).recordAdminAccountAction(admin, vendor.getId(),
                AuditLogService.AdminAccountAction.ACCOUNT_REACTIVATE, null);
        verify(eventPublisher).publishEvent(new AccountStatusChangedEvent(vendor.getEmail(),
                vendor.getDisplayName(), null, null));
    }

    @Test
    void reactivateRejectsActiveAccount() {
        assertConflict(() -> service.reactivate(admin.getId(), vendor.getId()));
        verifyNoInteractions(auditLogService, eventPublisher);
    }

    @Test
    void unknownAccountIsNotFound() {
        assertThatThrownBy(() -> service.reactivate(admin.getId(), UUID.randomUUID()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private static void assertConflict(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    private static UserAccount account(UserAccount.Role role, UserAccount.Status status) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setRole(role);
        account.setStatus(status);
        account.setEmail(role.name().toLowerCase() + "@example.com");
        account.setDisplayName(role.name());
        return account;
    }
}
