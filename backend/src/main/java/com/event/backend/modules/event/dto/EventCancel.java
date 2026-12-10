package com.event.backend.modules.event.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EventCancel(@NotBlank @Size(max = 1000) String reason) {
}
