package com.event.backend.modules.admin.dto;

import com.event.backend.modules.user.entity.UserAccount;

import java.time.LocalDateTime;
import java.util.UUID;

/** organizerStatus เป็น null เมื่อไม่ใช่ผู้จัดงาน */
public record UserSummary(UUID id, String displayName, String email, UserAccount.Role role,
                          UserAccount.Status status, UserAccount.OrganizerStatus organizerStatus,
                          LocalDateTime createdAt) {

    public static UserSummary from(UserAccount account) {
        return new UserSummary(account.getId(), account.getDisplayName(), account.getEmail(), account.getRole(),
                account.getStatus(), account.getOrganizerStatus(), account.getCreatedAt());
    }
}
