package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AccountStatusResponse;
import com.event.backend.modules.admin.dto.AccountSuspendRequest;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountStatusService {

    private final UserAccountRepository userAccountRepository;
    private final AccountSuspensionRepository accountSuspensionRepository;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher eventPublisher;

    /** Event ของผู้จัดงานที่ถูกระงับไม่ถูกแตะ งานที่เปิดแล้วเดินต่อ */
    @Transactional
    public AccountStatusResponse suspend(UUID adminId, UUID id, AccountSuspendRequest request) {
        // @NotBlank ไม่นับช่องว่างแบบ Unicode (เช่น U+3000) จึงตรวจซ้ำหลัง strip
        String reason = request.reason().strip();
        if (reason.isEmpty()) {
            throw new BusinessException("ต้องระบุเหตุผล");
        }
        UserAccount account = lock(id);
        if (account.getRole() == UserAccount.Role.ADMIN) {
            throw new BusinessException(HttpStatus.CONFLICT, "ระงับบัญชี Admin ไม่ได้");
        }
        // ระงับชั่วคราวอยู่เปลี่ยนเป็นถาวรได้เลย ไม่ต้องเปิดใช้งานก่อน
        boolean escalation = account.getStatus() == UserAccount.Status.SUSPENDED
                && request.type() == AccountSuspension.Type.PERMANENT;
        if (account.getStatus() != UserAccount.Status.ACTIVE && !escalation) {
            throw new BusinessException(HttpStatus.CONFLICT, "บัญชีนี้ถูกระงับอยู่แล้ว");
        }
        UserAccount admin = findAdmin(adminId);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

        if (escalation) {
            liftOpenSuspensions(id, admin, now);
        }
        AccountSuspension suspension = new AccountSuspension();
        suspension.setUser(account);
        suspension.setType(request.type());
        suspension.setReason(reason);
        suspension.setSuspendedBy(admin);
        suspension.setSuspendedAt(now);
        accountSuspensionRepository.save(suspension);
        account.setStatus(request.type() == AccountSuspension.Type.PERMANENT
                ? UserAccount.Status.BANNED : UserAccount.Status.SUSPENDED);
        userAccountRepository.save(account);

        auditLogService.recordAdminAccountAction(admin, account.getId(),
                AuditLogService.AdminAccountAction.ACCOUNT_SUSPEND,
                "type " + request.type().name() + " reason: " + reason);
        eventPublisher.publishEvent(new AccountStatusChangedEvent(account.getEmail(), account.getDisplayName(),
                request.type(), reason));
        return new AccountStatusResponse(account.getId(), account.getStatus(), now);
    }

    @Transactional
    public AccountStatusResponse reactivate(UUID adminId, UUID id) {
        UserAccount account = lock(id);
        if (account.getStatus() == UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.CONFLICT, "บัญชีนี้ใช้งานได้อยู่แล้ว");
        }
        UserAccount admin = findAdmin(adminId);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

        lift(account, admin, now);
        eventPublisher.publishEvent(new AccountStatusChangedEvent(account.getEmail(), account.getDisplayName(),
                null, null));
        return new AccountStatusResponse(account.getId(), account.getStatus(), now);
    }

    /** ปลดระงับโดยไม่ส่งอีเมล ผู้เรียกต้องล็อกแถวบัญชีไว้แล้วและอยู่ใน transaction */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lift(UserAccount account, UserAccount admin, LocalDateTime now) {
        liftOpenSuspensions(account.getId(), admin, now);
        account.setStatus(UserAccount.Status.ACTIVE);
        userAccountRepository.save(account);
        auditLogService.recordAdminAccountAction(admin, account.getId(),
                AuditLogService.AdminAccountAction.ACCOUNT_REACTIVATE, null);
    }

    private void liftOpenSuspensions(UUID userId, UserAccount admin, LocalDateTime now) {
        for (AccountSuspension suspension : accountSuspensionRepository.findByUser_IdAndLiftedAtIsNull(userId)) {
            suspension.setLiftedBy(admin);
            suspension.setLiftedAt(now);
        }
    }

    // ล็อกแถวไว้ ถ้า Admin สองคนกดพร้อมกัน คนที่สองจะเห็นสถานะใหม่และได้ 409
    private UserAccount lock(UUID id) {
        return userAccountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
    }

    private UserAccount findAdmin(UUID adminId) {
        return userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
    }
}
