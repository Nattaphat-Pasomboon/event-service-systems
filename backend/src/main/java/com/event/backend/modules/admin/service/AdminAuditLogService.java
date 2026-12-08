package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AuditLogEntry;
import com.event.backend.modules.admin.dto.AuditLogPage;
import com.event.backend.modules.admin.dto.TransactionSummary;
import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.audit.repository.AuditLogRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** แสดงเฉพาะการกระทำของ Admin การเข้าสู่ระบบหรืออัปโหลดของผู้ใช้อื่นอยู่ในตารางเดียวกันแต่ไม่แสดง */
@Service
@RequiredArgsConstructor
public class AdminAuditLogService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");
    private static final String USER_TARGET = "USER_ACCOUNT";

    private final AuditLogRepository auditLogRepository;
    private final UserAccountRepository userAccountRepository;

    /** actor คือบางส่วนของชื่อหรืออีเมลผู้ทำ from และ to นับรวมทั้งสองวัน */
    @Transactional(readOnly = true)
    public AuditLogPage list(String actor, String action, LocalDate from, LocalDate to, int page, int size) {
        String actorPattern = actor == null ? null : AdminUserService.toPattern(actor.strip());
        String actionName = parseAction(action);
        AdminTransactionService.DateRange range = AdminTransactionService.dateRange(from, to);
        Page<AuditLog> found = auditLogRepository.search(UserAccount.Role.ADMIN, actorPattern, actionName,
                range.from(), range.until(), AdminTransactionService.pageable(page, size, NEWEST_FIRST));

        Map<UUID, String> emailById = userAccountRepository.findAllById(found.getContent().stream()
                        .filter(log -> USER_TARGET.equals(log.getTargetType()))
                        .map(AuditLog::getTargetId)
                        .distinct()
                        .toList())
                .stream()
                .collect(Collectors.toMap(UserAccount::getId, UserAccount::getEmail));
        return new AuditLogPage(found.getContent().stream().map(log -> toEntry(log, emailById)).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    private static AuditLogEntry toEntry(AuditLog log, Map<UUID, String> emailById) {
        String code = log.getTargetCode() != null ? log.getTargetCode() : emailById.get(log.getTargetId());
        return new AuditLogEntry(log.getId(), log.getCreatedAt(), TransactionSummary.Party.from(log.getActor()),
                log.getAction(), log.getTargetType(), log.getTargetId(), code, log.getDetail());
    }

    private static String parseAction(String action) {
        if (action == null || action.isBlank()) {
            return null;
        }
        String wanted = action.strip().toUpperCase(Locale.ROOT);
        if (!AuditLogService.actionNameList().contains(wanted)) {
            throw new BusinessException("action ต้องเป็น " + String.join(", ", AuditLogService.actionNameList()));
        }
        return wanted;
    }
}
