package com.event.backend.modules.penalty.dto;

import com.event.backend.modules.penalty.entity.BookingAppeal;

import java.time.LocalDateTime;
import java.util.UUID;

public record BookingAppealView(UUID id, UUID vendorId, String vendorName, String message,
                                BookingAppeal.Status status, String decisionNote, LocalDateTime decidedAt,
                                LocalDateTime createdAt) {
}
