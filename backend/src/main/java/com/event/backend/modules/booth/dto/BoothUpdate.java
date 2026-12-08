package com.event.backend.modules.booth.dto;

import com.event.backend.modules.event.entity.EventBooth;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

/** ฟิลด์ที่เป็น null คือไม่แก้ */
public record BoothUpdate(
        @Pattern(regexp = ".*\\S.*", message = "ต้องไม่ว่าง") @Size(max = 10) String code,
        UUID zoneId,
        @DecimalMin("0.01") @Digits(integer = 3, fraction = 2) BigDecimal widthM,
        @DecimalMin("0.01") @Digits(integer = 3, fraction = 2) BigDecimal depthM,
        @Min(0) @Max(100000) Integer posX,
        @Min(0) @Max(100000) Integer posY,
        EventBooth.Status status) {
}
