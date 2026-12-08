package com.event.backend.modules.event.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Draft ต้องมีแค่ชื่อ ช่องที่เหลือเติมทีหลังได้ ความครบถ้วนตรวจตอนส่งตรวจ imageKey มาจาก POST /files */
public record EventCreate(
        @NotBlank @Size(max = 150) String name,
        @Size(max = 5000) String description,
        @Size(max = 255) String location,
        LocalDate startDate,
        LocalDate endDate,
        String imageKey) {
}
