package com.event.backend.modules.invoice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** taxId เป็นเลข 13 หลัก และต้องมีเมื่อจด VAT ผู้ที่ไม่จด VAT ส่ง null เพื่อล้าง */
public record OrganizerProfileForm(
        @NotNull Boolean vatRegistered,
        @Pattern(regexp = "\\d{13}", message = "เลขผู้เสียภาษีต้องเป็นตัวเลข 13 หลัก") String taxId) {
}
