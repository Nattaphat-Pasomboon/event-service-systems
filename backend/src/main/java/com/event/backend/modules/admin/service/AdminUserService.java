package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.UserHistory;
import com.event.backend.modules.admin.dto.UserPage;
import com.event.backend.modules.admin.dto.UserSummary;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.audit.repository.AuditLogRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final int MAX_SIZE = 100;
    private static final int MAX_QUERY_LENGTH = 100;
    // อีเมลเป็นตัวตัดสินเมื่อสมัครพร้อมกัน ลำดับข้ามหน้าจะได้ไม่สลับ
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("email"));
    // ประวัติที่ audit log ของบัญชีหนึ่งอาจยาวมาก (ทุกครั้งที่เข้าสู่ระบบ) จึงจำกัดจำนวนล่าสุด
    static final int HISTORY_LIMIT = 200;
    static final String USER_TARGET = "USER_ACCOUNT";
    private static final Set<String> SUSPENSION_ACTIONS =
            Arrays.stream(AuditLogService.AdminAccountAction.values()).map(Enum::name)
                    .collect(Collectors.toUnmodifiableSet());

    private final UserAccountRepository userAccountRepository;
    private final AuditLogRepository auditLogRepository;
    private final AccountSuspensionRepository accountSuspensionRepository;

    @Transactional(readOnly = true)
    public UserPage list(String q, String role, String status, String organizerStatus, int page, int size) {
        UserAccount.Role wantedRole = parse(UserAccount.Role.class, role, "role");
        UserAccount.Status wantedStatus = parse(UserAccount.Status.class, status, "status");
        UserAccount.OrganizerStatus wantedOrganizerStatus =
                parse(UserAccount.OrganizerStatus.class, organizerStatus, "organizerStatus");
        String keyword = q == null ? "" : q.strip();
        if (keyword.length() > MAX_QUERY_LENGTH) {
            throw new BusinessException("q ต้องยาวไม่เกิน " + MAX_QUERY_LENGTH + " ตัวอักษร");
        }
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        Page<UserAccount> found = userAccountRepository.search(wantedRole, wantedStatus, wantedOrganizerStatus,
                toPattern(keyword),
                PageRequest.of(page, size, NEWEST_FIRST));
        return new UserPage(found.getContent().stream().map(UserSummary::from).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public UserHistory history(UUID id) {
        UserAccount account = userAccountRepository.findById(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        List<UserHistory.Item> items = new ArrayList<>();
        // ขอเกินหนึ่งรายการ เพื่อรู้ว่ายังมีรายการเก่าที่ไม่ได้แสดงอีกหรือไม่
        List<AuditLog> auditLogs = auditLogRepository.findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(
                USER_TARGET, id, PageRequest.of(0, HISTORY_LIMIT + 1));
        boolean truncated = auditLogs.size() > HISTORY_LIMIT;
        for (AuditLog log : truncated ? auditLogs.subList(0, HISTORY_LIMIT) : auditLogs) {
            // การระงับ/เปิดใช้งานแสดงจาก account_suspension ด้านล่างแล้ว ไม่แสดงซ้ำ
            if (SUSPENSION_ACTIONS.contains(log.getAction())) {
                continue;
            }
            items.add(new UserHistory.Item("AUDIT", log.getAction(), log.getDetail(),
                    log.getActor().getDisplayName(), log.getCreatedAt()));
        }
        List<AccountSuspension> suspensions = accountSuspensionRepository.findByUser_IdOrderBySuspendedAtDesc(id);
        for (AccountSuspension suspension : suspensions) {
            items.add(new UserHistory.Item("SUSPENDED", suspension.getType().name(), suspension.getReason(),
                    suspension.getSuspendedBy().getDisplayName(), suspension.getSuspendedAt()));
            if (suspension.getLiftedAt() != null && !replacedByPermanent(suspension, suspensions)) {
                items.add(new UserHistory.Item("LIFTED", suspension.getType().name(), null,
                        suspension.getLiftedBy() == null ? null : suspension.getLiftedBy().getDisplayName(),
                        suspension.getLiftedAt()));
            }
        }
        items.sort(Comparator.comparing(UserHistory.Item::at, Comparator.nullsLast(Comparator.reverseOrder())));
        return new UserHistory(UserSummary.from(account), items, truncated);
    }

    /** ชั่วคราวที่ถูกเปลี่ยนเป็นถาวรถูกปิดด้วย lifted_at แต่บัญชีไม่เคยกลับมาใช้งานได้ จึงไม่ใช่การปลดระงับ */
    private static boolean replacedByPermanent(AccountSuspension closed, List<AccountSuspension> all) {
        return closed.getType() == AccountSuspension.Type.TEMPORARY && all.stream()
                .anyMatch(next -> next.getType() == AccountSuspension.Type.PERMANENT
                        && next.getSuspendedAt().equals(closed.getLiftedAt()));
    }

    /** null เมื่อไม่มีคำค้น ไม่เช่นนั้นเป็น %คำค้น% ตัวพิมพ์เล็ก โดย escape ตัวอักษรพิเศษของ LIKE */
    static String toPattern(String keyword) {
        if (keyword.isEmpty()) {
            return null;
        }
        String escaped = keyword.toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + escaped + "%";
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Arrays.stream(type.getEnumConstants())
                .filter(constant -> constant.name().equalsIgnoreCase(value.strip()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(name + " ต้องเป็น " + String.join(", ",
                        Arrays.stream(type.getEnumConstants()).map(Enum::name).toList())));
    }
}
