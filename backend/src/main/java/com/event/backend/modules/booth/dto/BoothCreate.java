package com.event.backend.modules.booth.dto;

import com.event.backend.modules.event.entity.EventBooth;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

/** posX/posY เว้นทั้งคู่ได้เมื่อกรอกเป็นรายการ status ที่เป็น null คือ AVAILABLE */
public record BoothCreate(
        @NotBlank @Size(max = 10) String code,
        @NotNull UUID zoneId,
        @NotNull @DecimalMin("0.01") @Digits(integer = 3, fraction = 2) BigDecimal widthM,
        @NotNull @DecimalMin("0.01") @Digits(integer = 3, fraction = 2) BigDecimal depthM,
        @Min(0) @Max(100000) Integer posX,
        @Min(0) @Max(100000) Integer posY,
        EventBooth.Status status) {
}
