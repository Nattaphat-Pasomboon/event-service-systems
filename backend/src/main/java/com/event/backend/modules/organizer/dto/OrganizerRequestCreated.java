package com.event.backend.modules.organizer.dto;

import com.event.backend.modules.admin.entity.OrganizerRequest;

import java.time.LocalDateTime;
import java.util.UUID;

public record OrganizerRequestCreated(UUID id, String code, OrganizerRequest.Status status,
                                      LocalDateTime submittedAt, LocalDateTime reviewDueAt) {
}
