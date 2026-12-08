package com.event.backend.modules.admin.dto;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * targetCode คือเลขที่ของรายการ (เช่น ORG-0011) ถ้าเป็นบัญชีผู้ใช้ซึ่งไม่มีเลขที่ จะเป็นอีเมลของบัญชีนั้น
 */
public record AuditLogEntry(Long id, LocalDateTime createdAt, TransactionSummary.Party actor, String action,
                            String targetType, UUID targetId, String targetCode, String detail) {
}
