package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.OrganizerRequest;

import java.time.LocalDateTime;
import java.util.UUID;

public record OrganizerDecisionResponse(UUID id, String code, OrganizerRequest.Status status,
                                        LocalDateTime reviewedAt) {
}
