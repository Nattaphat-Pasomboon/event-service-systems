package com.event.backend.modules.audit.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.audit.repository.AuditLogRepository;
import com.event.backend.modules.user.entity.UserAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    public enum AccountAction { ACCOUNT_REGISTER, ACCOUNT_LOGIN, ADMIN_CREATE }

    private final AuditLogRepository auditLogRepository;

    // MANDATORY: log ต้องอยู่ใน transaction เดียวกับงานที่บันทึก จะได้ไม่มี log ของงานที่ rollback
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAccountAction(UserAccount account, AccountAction action) {
        AuditLog log = new AuditLog();
        log.setActor(account);
        log.setAction(action.name());
        log.setTargetType("USER_ACCOUNT");
        log.setTargetId(account.getId());
        log.setDetail("role " + account.getRole().name());
        log.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        auditLogRepository.save(log);
    }
}
