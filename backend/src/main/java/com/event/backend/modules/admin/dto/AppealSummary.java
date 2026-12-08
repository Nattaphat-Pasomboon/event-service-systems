package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.user.entity.UserAccount;

import java.time.LocalDateTime;
import java.util.UUID;

/** suspensionLiftedAt ไม่เป็น null เมื่อการระงับที่อุทธรณ์ถูกปิดไปแล้ว (เปิดใช้งาน หรือเปลี่ยนเป็นถาวร) */
public record AppealSummary(UUID id, String code, UUID userId, String displayName, String email,
                            UserAccount.Role role, AccountSuspension.Type suspensionType,
                            LocalDateTime suspensionLiftedAt, Appeal.Status status, LocalDateTime createdAt) {
}
