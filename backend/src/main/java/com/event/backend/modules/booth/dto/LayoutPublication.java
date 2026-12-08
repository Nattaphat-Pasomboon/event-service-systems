package com.event.backend.modules.booth.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record LayoutPublication(UUID eventId, LocalDateTime publishedAt) {
}
