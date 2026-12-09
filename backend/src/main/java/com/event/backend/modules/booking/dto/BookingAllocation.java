package com.event.backend.modules.booking.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record BookingAllocation(@NotNull UUID boothId) {
}
