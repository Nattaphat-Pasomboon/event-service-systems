package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.entity.AccountSuspension;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * คำอุทธรณ์ของผู้ใช้เอง decisionNote คือข้อความที่ Admin เขียนถึงผู้ใช้ตอนตัดสิน
 * suspensionActive เป็น false เมื่อการระงับที่อุทธรณ์ถูกปิดไปแล้ว
 */
public record MyAppealView(UUID id, String code, Appeal.Status status, String message, int attachmentCount,
                           LocalDateTime createdAt, String decisionNote, LocalDateTime decidedAt,
                           AccountSuspension.Type suspensionType, String suspensionReason,
                           boolean suspensionActive) {
}
