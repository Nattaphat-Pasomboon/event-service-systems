package com.event.backend.modules.booth.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** บูธที่ไม่อยู่ใน boothList คงตำแหน่งเดิม */
public record LayoutSave(@NotNull @Size(max = 500) List<@NotNull @Valid Position> boothList) {

    /** posX/posY เป็น null ทั้งคู่คือเอาบูธออกจากผัง */
    public record Position(
            @NotNull UUID boothId,
            @Min(0) @Max(100000) Integer posX,
            @Min(0) @Max(100000) Integer posY) {
    }
}
