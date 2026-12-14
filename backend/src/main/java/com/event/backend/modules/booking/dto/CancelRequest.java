package com.event.backend.modules.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelRequest(@NotBlank(message = "ต้องระบุเหตุผลการยกเลิก") @Size(max = 400) String reason) {
}
