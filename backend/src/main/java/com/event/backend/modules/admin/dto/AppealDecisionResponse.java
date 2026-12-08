package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.user.entity.UserAccount;

import java.time.LocalDateTime;
import java.util.UUID;

public record AppealDecisionResponse(UUID id, String code, Appeal.Status status,
                                     UserAccount.Status accountStatus, LocalDateTime decidedAt) {
}
