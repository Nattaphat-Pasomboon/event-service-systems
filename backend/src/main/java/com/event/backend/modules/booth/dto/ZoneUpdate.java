package com.event.backend.modules.booth.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** ฟิลด์ที่เป็น null คือไม่แก้ */
public record ZoneUpdate(
        @Pattern(regexp = ".*\\S.*", message = "ต้องไม่ว่าง") @Size(max = 50) String name,
        @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal price) {
}
