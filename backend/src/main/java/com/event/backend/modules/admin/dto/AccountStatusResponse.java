package com.event.backend.modules.admin.dto;

import com.event.backend.modules.user.entity.UserAccount;

import java.time.LocalDateTime;
import java.util.UUID;

public record AccountStatusResponse(UUID id, UserAccount.Status status, LocalDateTime changedAt) {
}
