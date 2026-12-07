package com.event.backend.modules.auth.dto;

import com.event.backend.modules.user.entity.UserAccount;

import java.util.UUID;

public record AccountResponse(UUID id, String email, String displayName,
                              UserAccount.Role role, UserAccount.Status status,
                              UserAccount.OrganizerStatus organizerStatus) {

    public static AccountResponse from(UserAccount account) {
        return new AccountResponse(account.getId(), account.getEmail(), account.getDisplayName(),
                account.getRole(), account.getStatus(), account.getOrganizerStatus());
    }
}
