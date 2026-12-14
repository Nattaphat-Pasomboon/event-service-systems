package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.Appeal;

import java.time.LocalDateTime;
import java.util.UUID;

public record AppealSubmitted(UUID id, String code, Appeal.Status status, int attachmentCount,
                              LocalDateTime createdAt) {
}
