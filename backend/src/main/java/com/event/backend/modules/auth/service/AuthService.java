package com.event.backend.modules.auth.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.auth.dto.*;
import com.event.backend.modules.user.dto.VendorProfileView;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.UserAccountRepository;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import com.event.backend.modules.user.service.ShopImageService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserAccountRepository userAccountRepository;
    private final VendorProfileRepository vendorProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditLogService auditLogService;
    private final AccountSuspensionRepository accountSuspensionRepository;
    private final ShopImageService shopImageService;

    private volatile String dummyHash;

    private String dummyHash() {
        String hash = dummyHash;
        if (hash == null) {
            hash = passwordEncoder.encode("not-a-real-password");
            dummyHash = hash;
        }
        return hash;
    }

    @Transactional
    public TokenResponse register(RegisterRequest request) {
        boolean vendor = request.role() == RegisterRequest.Role.VENDOR;
        if (vendor && (request.shopName() == null || request.shopName().isBlank())) {
            throw new BusinessException("ต้องระบุ shopName เมื่อ role เป็น VENDOR");
        }
        UserAccount account = createAccount(request.email(), request.password(),
                request.displayName(), request.phone(), request.role().accountRole());
        if (vendor) {
            VendorProfile profile = new VendorProfile();
            profile.setUser(account);
            profile.setShopName(request.shopName().trim());
            vendorProfileRepository.save(profile);
        }
        auditLogService.recordAccountAction(account, AuditLogService.AccountAction.ACCOUNT_REGISTER);
        return toToken(account);
    }

    @Transactional
    public void createAdminIfAbsent(String email, String password) {
        userAccountRepository.findByEmail(normalize(email)).ifPresentOrElse(
                existing -> {
                    if (existing.getRole() != UserAccount.Role.ADMIN) {
                        throw new IllegalStateException("ADMIN_EMAIL ถูกใช้โดยบัญชีที่ไม่ใช่ ADMIN");
                    }
                },
                () -> {
                    String normalized = normalize(email);
                    if (normalized.length() > 150 || !normalized.matches("[^@\s]+@[^@\s]+")) {
                        throw new IllegalStateException("ADMIN_EMAIL ต้องเป็นอีเมลที่ยาวไม่เกิน 150 ตัว");
                    }
                    if (!password.matches("[\\x21-\\x7E]{8,72}")) {
                        throw new IllegalStateException("ADMIN_PASSWORD ต้องเป็นอักษร ASCII 8-72 ตัว");
                    }
                    UserAccount admin = createAccount(email, password, "Administrator", null, UserAccount.Role.ADMIN);
                    auditLogService.recordAccountAction(admin, AuditLogService.AccountAction.ADMIN_CREATE);
                });
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {
        UserAccount found = userAccountRepository.findByEmail(normalize(request.email())).orElse(null);
        // ไม่มีอีเมลนี้ก็ตรวจรหัสผ่านกับค่าหลอก ให้ใช้เวลาใกล้เคียงกัน ไม่บอกว่าอีเมลนี้มีอยู่หรือไม่
        boolean matches = passwordEncoder.matches(request.password(),
                found != null ? found.getPasswordHash() : dummyHash());
        if (found == null || !matches) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "อีเมลหรือรหัสผ่านไม่ถูกต้อง");
        }
        UserAccount account = found;
        auditLogService.recordAccountAction(account, AuditLogService.AccountAction.ACCOUNT_LOGIN);
        return toToken(account);
    }

    @Transactional(readOnly = true)
    public AccountResponse findAccount(UUID userId) {
        return userAccountRepository.findById(userId)
                .map(this::toResponse)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
    }

    private UserAccount createAccount(String email, String password, String displayName,
                                      String phone, UserAccount.Role role) {
        String normalized = normalize(email);
        if (userAccountRepository.existsByEmail(normalized)) {
            throw new BusinessException(HttpStatus.CONFLICT, "อีเมลนี้ถูกใช้แล้ว");
        }
        UserAccount account = new UserAccount();
        account.setEmail(normalized);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setDisplayName(displayName.trim());
        account.setPhone(phone);
        account.setRole(role);
        if (role == UserAccount.Role.ORGANIZER) {
            // สมัครเป็นผู้จัดงานได้ แต่ใช้สิทธิ์ ORGANIZER ไม่ได้จนกว่า Admin จะอนุมัติ
            account.setOrganizerStatus(UserAccount.OrganizerStatus.PENDING);
        }
        account.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        try {
            // flush ทันที เพื่อให้ unique key ของอีเมลฟ้องตรงนี้เมื่อมีคนสมัครพร้อมกัน
            return userAccountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException duplicate) {
            throw new BusinessException(HttpStatus.CONFLICT, "อีเมลนี้ถูกใช้แล้ว");
        }
    }

    private TokenResponse toToken(UserAccount account) {
        return new TokenResponse(jwtService.issue(account), toResponse(account));
    }

    private AccountResponse toResponse(UserAccount account) {
        AccountResponse.Suspension suspension = account.getStatus() == UserAccount.Status.ACTIVE ? null
                : accountSuspensionRepository.findByUser_IdAndLiftedAtIsNull(account.getId()).stream()
                .max(Comparator.comparing(AccountSuspension::getSuspendedAt))
                .map(found -> new AccountResponse.Suspension(found.getType(), found.getReason(),
                        found.getSuspendedAt()))
                .orElse(null);
        VendorProfileView profile = account.getRole() != UserAccount.Role.VENDOR ? null
                : vendorProfileRepository.findByUser_Id(account.getId())
                .map(found -> VendorProfileView.from(found, account, shopImageService.url(found.getImageKey())))
                .orElse(null);
        return AccountResponse.from(account, suspension, profile);
    }

    /** รูปแบบอีเมลที่ใช้ค้นบัญชีและเป็นคีย์ของตัวจำกัดล็อกอิน ต้องเป็นสูตรเดียวกัน */
    public static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
