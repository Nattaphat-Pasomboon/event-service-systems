package com.event.backend.modules.refund.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefundComplaint(@NotBlank @Size(max = 1000) String detail) {
}
