package com.event.backend.modules.admin.dto;

import java.time.LocalDateTime;

public record DocumentUrlResponse(String url, LocalDateTime expiresAt) {
}
