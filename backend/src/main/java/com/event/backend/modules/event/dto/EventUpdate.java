package com.event.backend.modules.event.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** ช่องที่ไม่ส่งหรือเป็น null คงค่าเดิม ส่งข้อความว่างเพื่อล้าง description, location หรือ imageKey */
public record EventUpdate(
        @Pattern(regexp = "(?s).*\\S.*", message = "ต้องไม่เว้นว่าง") @Size(max = 150) String name,
        @Size(max = 5000) String description,
        @Size(max = 255) String location,
        LocalDate startDate,
        LocalDate endDate,
        String imageKey) {
}
