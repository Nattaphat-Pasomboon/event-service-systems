package com.event.backend.modules.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BookingSubmit(@NotBlank @Size(max = 100) String productCategory,
                            @Size(max = 2000) String productDetail) {
}
