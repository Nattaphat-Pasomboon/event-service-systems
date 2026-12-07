package com.event.backend.modules.event.dto;

import com.event.backend.modules.event.entity.Event;

import java.time.LocalDateTime;
import java.util.UUID;

public record EventSubmissionResponse(UUID id, String code, Event.Status status,
                                      LocalDateTime submittedAt, LocalDateTime reviewDueAt) {
}
