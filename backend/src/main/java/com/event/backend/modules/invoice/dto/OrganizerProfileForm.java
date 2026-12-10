package com.event.backend.modules.invoice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** แทนที่ทั้งโปรไฟล์ บัญชีธนาคารต้องครบสามช่องหรือไม่ส่งเลย */
public record OrganizerProfileForm(
        @NotNull Boolean vatRegistered,
        @Pattern(regexp = "\\d{13}", message = "เลขผู้เสียภาษีต้องเป็นตัวเลข 13 หลัก") String taxId,
        @Size(max = 100) String bankName,
        @Size(max = 150) String bankAccountName,
        @Pattern(regexp = "\\d{10,15}", message = "เลขบัญชีต้องเป็นตัวเลข 10-15 หลัก ไม่มีขีด")
        String bankAccountNumber,
        @Pattern(regexp = "0\\d{9}|\\d{13}|\\d{15}",
                message = "พร้อมเพย์ต้องเป็นเบอร์โทร 10 หลัก เลขบัตร 13 หลัก หรือ e-Wallet 15 หลัก")
        String promptPayId) {

    /** ช่องที่หน้าเว็บส่งมาเป็นข้อความว่างนับเป็นไม่ได้กรอก ทำก่อนตรวจรูปแบบ */
    public OrganizerProfileForm {
        taxId = trimToNull(taxId);
        bankName = trimToNull(bankName);
        bankAccountName = trimToNull(bankAccountName);
        bankAccountNumber = trimToNull(bankAccountNumber);
        promptPayId = trimToNull(promptPayId);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
