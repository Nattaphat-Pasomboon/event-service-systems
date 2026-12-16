package com.event.backend.modules.takeover.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record TakeoverView(UUID eventId, String eventCode, UUID organizerId, String organizerEmail,
                           LocalDateTime startedAt) {
}
