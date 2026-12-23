package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AppealDecisionRequest;
import com.event.backend.modules.admin.dto.AppealDecisionResponse;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AppealDecisionServiceTest {

    private final AppealRepository appealRepository = mock(AppealRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AccountSuspensionRepository suspensionRepository = mock(AccountSuspensionRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final AppealDecisionService service = new AppealDecisionService(appealRepository,
            userAccountRepository,
            new AccountStatusService(userAccountRepository, suspensionRepository, auditLogService, eventPublisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE)),
            auditLogService, eventPublisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UserAccount admin = account(UserAccount.Role.ADMIN, UserAccount.Status.ACTIVE);
    private final UserAccount vendor = account(UserAccount.Role.VENDOR, UserAccount.Status.SUSPENDED);
    private final AccountSuspension suspension = new AccountSuspension();
    private final Appeal appeal = new Appeal();

    @BeforeEach
    void givenPendingAppeal() {
        suspension.setUser(vendor);
        appeal.setId(UUID.randomUUID());
        appeal.setCode("AP-0001");
        appeal.setSuspension(suspension);
        appeal.setStatus(Appeal.Status.PENDING);
        when(appealRepository.findUserIdById(appeal.getId())).thenReturn(Optional.of(vendor.getId()));
        when(appealRepository.findById(appeal.getId())).thenReturn(Optional.of(appeal));
        when(userAccountRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(userAccountRepository.findByIdForUpdate(vendor.getId())).thenReturn(Optional.of(vendor));
        when(suspensionRepository.findByUser_IdAndLiftedAtIsNull(vendor.getId())).thenReturn(List.of(suspension));
    }

    @Test
    void acceptReactivatesAccountAndSendsOneNotice() {
        AppealDecisionResponse result = decide(AppealDecisionRequest.Decision.ACCEPT, "  ยอมรับคำชี้แจง  ");

        assertThat(result.status()).isEqualTo(Appeal.Status.ACCEPTED);
        assertThat(result.accountStatus()).isEqualTo(UserAccount.Status.ACTIVE);
        assertThat(suspension.getLiftedBy()).isSameAs(admin);
        assertThat(appeal.getDecisionNote()).isEqualTo("ยอมรับคำชี้แจง");
        assertThat(appeal.getDecidedBy()).isSameAs(admin);
        assertThat(appeal.getDecidedAt()).isNotNull();
        verify(auditLogService).recordAdminAccountAction(admin, vendor.getId(),
                AuditLogService.AdminAccountAction.ACCOUNT_REACTIVATE, null);
        verify(auditLogService).recordAppealAction(admin, appeal.getId(), "AP-0001",
                AuditLogService.AppealAction.APPEAL_ACCEPT, "accepted reason: ยอมรับคำชี้แจง");
        verify(eventPublisher).publishEvent(new AppealDecidedEvent("AP-0001", vendor.getEmail(),
                vendor.getDisplayName(), true, "ยอมรับคำชี้แจง"));
        verifyNoMoreInteractions(eventPublisher);
    }

    @Test
    void rejectKeepsSuspension() {
        AppealDecisionResponse result = decide(AppealDecisionRequest.Decision.REJECT, "หลักฐานไม่พอ");

        assertThat(result.status()).isEqualTo(Appeal.Status.REJECTED);
        assertThat(result.accountStatus()).isEqualTo(UserAccount.Status.SUSPENDED);
        assertThat(suspension.getLiftedAt()).isNull();
        verify(eventPublisher).publishEvent(new AppealDecidedEvent("AP-0001", vendor.getEmail(),
                vendor.getDisplayName(), false, "หลักฐานไม่พอ"));
    }

    @Test
    void decidedAppealCannotBeDecidedAgain() {
        appeal.setStatus(Appeal.Status.REJECTED);

        assertError(HttpStatus.CONFLICT, "คำอุทธรณ์นี้พิจารณาแล้ว",
                () -> decide(AppealDecisionRequest.Decision.ACCEPT, "x"));
        assertThat(vendor.getStatus()).isEqualTo(UserAccount.Status.SUSPENDED);
        verifyNoInteractions(auditLogService, eventPublisher);
    }

    @Test
    void acceptingAppealOfReplacedSuspensionDoesNotLiftTheNewOne() {
        suspension.setLiftedAt(LocalDateTime.now());
        vendor.setStatus(UserAccount.Status.BANNED);

        assertError(HttpStatus.CONFLICT, "การระงับที่อุทธรณ์ถูกแทนที่แล้ว บัญชีถูกระงับด้วยรายการใหม่",
                () -> decide(AppealDecisionRequest.Decision.ACCEPT, "x"));
        assertThat(vendor.getStatus()).isEqualTo(UserAccount.Status.BANNED);
        assertThat(appeal.getStatus()).isEqualTo(Appeal.Status.PENDING);

        // ปิดเรื่องด้วยการไม่รับได้ เพื่อไม่ให้ค้างในคิว
        assertThat(decide(AppealDecisionRequest.Decision.REJECT, "x").status()).isEqualTo(Appeal.Status.REJECTED);
    }

    @Test
    void acceptingAfterAccountAlreadyReactivatedOnlyClosesAppeal() {
        suspension.setLiftedAt(LocalDateTime.now());
        vendor.setStatus(UserAccount.Status.ACTIVE);

        assertThat(decide(AppealDecisionRequest.Decision.ACCEPT, "x").status()).isEqualTo(Appeal.Status.ACCEPTED);
        verify(auditLogService, never()).recordAdminAccountAction(any(), any(), any(), any());
    }

    @Test
    void blankMessageAndUnknownAppealAreRejected() {
        assertError(HttpStatus.BAD_REQUEST, "ต้องเขียนข้อความแจ้งผู้ใช้",
                () -> decide(AppealDecisionRequest.Decision.REJECT, "　　"));
        assertError(HttpStatus.NOT_FOUND, "ไม่พบคำอุทธรณ์", () -> service.decide(admin.getId(), UUID.randomUUID(),
                new AppealDecisionRequest(AppealDecisionRequest.Decision.REJECT, "x")));
        verifyNoInteractions(auditLogService, eventPublisher);
    }

    private AppealDecisionResponse decide(AppealDecisionRequest.Decision decision, String reason) {
        return service.decide(admin.getId(), appeal.getId(), new AppealDecisionRequest(decision, reason));
    }

    private static void assertError(HttpStatus expected, String message, Runnable action) {
        assertThatThrownBy(action::run).hasMessage(message).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(expected));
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
