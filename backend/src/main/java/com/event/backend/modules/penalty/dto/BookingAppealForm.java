package com.event.backend.modules.penalty.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BookingAppealForm(@NotBlank @Size(max = 2000) String message) {
}
