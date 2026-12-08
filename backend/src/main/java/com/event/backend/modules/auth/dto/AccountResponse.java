package com.event.backend.modules.auth.dto;

import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.user.entity.UserAccount;

import java.time.LocalDateTime;
import java.util.UUID;

/** suspension เป็น null เมื่อบัญชีใช้งานได้ */
public record AccountResponse(UUID id, String email, String displayName,
                              UserAccount.Role role, UserAccount.Status status,
                              UserAccount.OrganizerStatus organizerStatus,
                              Suspension suspension) {

    public record Suspension(AccountSuspension.Type type, String reason, LocalDateTime suspendedAt) {
    }

    public static AccountResponse from(UserAccount account, Suspension suspension) {
        return new AccountResponse(account.getId(), account.getEmail(), account.getDisplayName(),
                account.getRole(), account.getStatus(), account.getOrganizerStatus(), suspension);
    }
}
