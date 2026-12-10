package com.event.backend.modules.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** แทนที่ทั้งโปรไฟล์ ช่องที่ไม่บังคับถ้าไม่ส่งหรือเป็นค่าว่างจะถูกล้าง */
public record VendorProfileUpdate(
        @NotBlank @Size(max = 150) String shopName,
        @Size(max = 1000) String description,
        @Size(max = 100) String productCategory,
        @NotBlank @Size(max = 100) String contactName,
        @NotBlank @Size(max = 20) String phone,
        // key ที่ได้จาก POST /files?purpose=SHOP_IMAGE ไม่ส่งคือเอารูปออก
        @Size(max = 255) String imageKey) {
}
