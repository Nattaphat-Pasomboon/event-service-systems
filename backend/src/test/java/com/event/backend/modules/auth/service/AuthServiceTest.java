package com.event.backend.modules.auth.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.auth.dto.AccountResponse;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.auth.dto.LoginRequest;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.dto.TokenResponse;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.UserAccountRepository;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final VendorProfileRepository vendorProfileRepository = mock(VendorProfileRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final JwtService jwtService = new JwtService("test-secret-key-that-is-at-least-32-bytes", 60_000);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final AccountSuspensionRepository accountSuspensionRepository = mock(AccountSuspensionRepository.class);
    private final AuthService authService = new AuthService(
            userAccountRepository, vendorProfileRepository, passwordEncoder, jwtService, auditLogService,
            accountSuspensionRepository, org.mockito.Mockito.mock(com.event.backend.modules.user.service.ShopImageService.class), java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final RegisterRequest vendorRequest = new RegisterRequest(RegisterRequest.Role.VENDOR,
            " Shop@Example.com ", "password123", "Somchai", "0800000000", "Coffee");

    @BeforeEach
    void assignIdOnSave() {
        when(userAccountRepository.saveAndFlush(any())).thenAnswer(call -> {
            UserAccount account = call.getArgument(0);
            account.setId(UUID.randomUUID());
            return account;
        });
    }

    @Test
    void registerVendorStoresHashedPasswordAndShop() {
        TokenResponse response = authService.register(vendorRequest);

        ArgumentCaptor<VendorProfile> profile = ArgumentCaptor.forClass(VendorProfile.class);
        verify(vendorProfileRepository).save(profile.capture());
        UserAccount account = profile.getValue().getUser();
        assertThat(profile.getValue().getShopName()).isEqualTo("Coffee");
        assertThat(account.getEmail()).isEqualTo("shop@example.com");
        assertThat(account.getRole()).isEqualTo(UserAccount.Role.VENDOR);
        assertThat(passwordEncoder.matches("password123", account.getPasswordHash())).isTrue();
        assertThat(jwtService.readUserId(response.accessToken())).isEqualTo(account.getId());
        verify(auditLogService).recordAccountAction(account, AuditLogService.AccountAction.ACCOUNT_REGISTER);
    }

    @Test
    void registerOrganizerCreatesNoShop() {
        authService.register(new RegisterRequest(RegisterRequest.Role.ORGANIZER,
                "org@example.com", "password123", "Somchai", "0800000000", null));

        ArgumentCaptor<UserAccount> account = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).saveAndFlush(account.capture());
        assertThat(account.getValue().getRole()).isEqualTo(UserAccount.Role.ORGANIZER);
        // ยังใช้สิทธิ์ผู้จัดงานไม่ได้จนกว่า Admin จะอนุมัติ
        assertThat(account.getValue().getOrganizerStatus()).isEqualTo(UserAccount.OrganizerStatus.PENDING);
        verifyNoInteractions(vendorProfileRepository);
    }

    @Test
    void registerVendorHasNoOrganizerStatus() {
        authService.register(new RegisterRequest(RegisterRequest.Role.VENDOR,
                "shop@example.com", "password123", "Somchai", "0800000000", "ร้านตัวอย่าง"));

        ArgumentCaptor<UserAccount> account = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).saveAndFlush(account.capture());
        assertThat(account.getValue().getOrganizerStatus()).isNull();
    }

    @Test
    void registerVendorRequiresShopName() {
        RegisterRequest request = new RegisterRequest(RegisterRequest.Role.VENDOR,
                "shop@example.com", "password123", "Somchai", "0800000000", " ");

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessage("ต้องระบุ shopName เมื่อ role เป็น VENDOR");
        verify(userAccountRepository, never()).saveAndFlush(any());
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(userAccountRepository.existsByEmail("shop@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(vendorRequest))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessage("อีเมลนี้ถูกใช้แล้ว");
        verify(userAccountRepository, never()).saveAndFlush(any());
    }

    @Test
    void loginRejectsWrongPassword() {
        givenAccount(UserAccount.Status.ACTIVE);

        assertThatThrownBy(() -> authService.login(new LoginRequest("shop@example.com", "wrong-password")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED))
                .hasMessage("อีเมลหรือรหัสผ่านไม่ถูกต้อง");
        verifyNoInteractions(auditLogService);
    }

    @Test
    void loginOfAnUnknownEmailStillChecksAPasswordSoTheTimingDoesNotRevealIt() {
        when(userAccountRepository.findByEmail("nobody@example.com")).thenReturn(java.util.Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@example.com", "whatever123")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED))
                .hasMessage("อีเมลหรือรหัสผ่านไม่ถูกต้อง");
        // อีเมลที่ไม่มีก็ยังถูกตรวจกับค่าหลอก ใช้เวลาของ bcrypt เท่ากับอีเมลที่มีอยู่
        assertThat(authService).extracting("dummyHash").isInstanceOf(String.class);
        verifyNoInteractions(auditLogService);
    }

    @Test
    void loginOfBannedAccountReturnsSuspensionReason() {
        UserAccount account = givenAccount(UserAccount.Status.BANNED);
        AccountSuspension suspension = new AccountSuspension();
        suspension.setType(AccountSuspension.Type.PERMANENT);
        suspension.setReason("ทุจริต");
        suspension.setSuspendedAt(LocalDateTime.of(2026, 12, 1, 10, 0));
        when(accountSuspensionRepository.findByUser_IdAndLiftedAtIsNull(account.getId()))
                .thenReturn(List.of(suspension));

        TokenResponse response = authService.login(new LoginRequest("shop@example.com", "password123"));

        assertThat(response.account().suspension()).isEqualTo(new AccountResponse.Suspension(
                AccountSuspension.Type.PERMANENT, "ทุจริต", LocalDateTime.of(2026, 12, 1, 10, 0)));
    }

    @Test
    void loginAllowsSuspendedAccountSoItCanAppeal() {
        UserAccount account = givenAccount(UserAccount.Status.SUSPENDED);

        TokenResponse response = authService.login(new LoginRequest("shop@example.com", "password123"));

        assertThat(jwtService.readUserId(response.accessToken())).isEqualTo(account.getId());
        verify(auditLogService).recordAccountAction(account, AuditLogService.AccountAction.ACCOUNT_LOGIN);
    }

    @Test
    void createAdminRejectsEmailOwnedByAnotherRole() {
        givenAccount(UserAccount.Status.ACTIVE);

        assertThatThrownBy(() -> authService.createAdminIfAbsent("shop@example.com", "password123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("ADMIN_EMAIL ถูกใช้โดยบัญชีที่ไม่ใช่ ADMIN");
        verify(userAccountRepository, never()).saveAndFlush(any());
    }

    @Test
    void createAdminSavesAdminAccountWhenEmailIsFree() {
        authService.createAdminIfAbsent("root@example.com", "password123");

        ArgumentCaptor<UserAccount> account = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).saveAndFlush(account.capture());
        assertThat(account.getValue().getRole()).isEqualTo(UserAccount.Role.ADMIN);
        assertThat(account.getValue().getEmail()).isEqualTo("root@example.com");
        verify(auditLogService).recordAccountAction(account.getValue(), AuditLogService.AccountAction.ADMIN_CREATE);
    }

    @Test
    void registerReturnsConflictWhenEmailIsTakenConcurrently() {
        // when(...) จะเรียก answer เดิมจาก @BeforeEach ด้วย null จึงต้อง stub ทับด้วย doThrow
        doThrow(new DataIntegrityViolationException("uk")).when(userAccountRepository).saveAndFlush(any());

        assertThatThrownBy(() -> authService.register(vendorRequest))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessage("อีเมลนี้ถูกใช้แล้ว");
        verifyNoInteractions(vendorProfileRepository);
    }

    @Test
    void createAdminRejectsValueThatIsNotAnEmail() {
        assertThatThrownBy(() -> authService.createAdminIfAbsent("admin", "password123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("ADMIN_EMAIL ต้องเป็นอีเมลที่ยาวไม่เกิน 150 ตัว");
        verify(userAccountRepository, never()).saveAndFlush(any());
    }

    @Test
    void createAdminRejectsTooLongEmail() {
        String email = "a".repeat(150) + "@example.com";

        assertThatThrownBy(() -> authService.createAdminIfAbsent(email, "password123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("ADMIN_EMAIL ต้องเป็นอีเมลที่ยาวไม่เกิน 150 ตัว");
        verify(userAccountRepository, never()).saveAndFlush(any());
    }

    @Test
    void createAdminRejectsShortPassword() {
        assertThatThrownBy(() -> authService.createAdminIfAbsent("root@example.com", "short"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("ADMIN_PASSWORD ต้องเป็นอักษร ASCII 8-72 ตัว");
        verify(userAccountRepository, never()).saveAndFlush(any());
    }

    private UserAccount givenAccount(UserAccount.Status status) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setEmail("shop@example.com");
        account.setRole(UserAccount.Role.VENDOR);
        account.setStatus(status);
        account.setPasswordHash(passwordEncoder.encode("password123"));
        when(userAccountRepository.findByEmail("shop@example.com")).thenReturn(Optional.of(account));
        return account;
    }
}
