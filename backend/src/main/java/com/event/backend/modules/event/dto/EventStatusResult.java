package com.event.backend.modules.event.dto;

import com.event.backend.modules.event.entity.Event;

import java.time.LocalDateTime;
import java.util.UUID;

public record EventStatusResult(UUID eventId, String code, Event.Status status, LocalDateTime changedAt) {
}
