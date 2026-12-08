package com.event.backend.modules.organizer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** ค่า *Key มาจาก POST /files, businessDetail ใช้เก็บรายละเอียดกิจการและประวัติการจัดงาน */
public record OrganizerRequestCreate(
        @NotBlank @Size(max = 100) String contactName,
        @NotBlank @Email @Size(max = 150) String contactEmail,
        // ต้องมีตัวเลขอย่างน้อย 9 ตัว ไม่ใช่แค่สัญลักษณ์
        @NotBlank @Pattern(regexp = "(?=(?:[^0-9]*[0-9]){9})[0-9+() -]{9,20}") String contactPhone,
        @NotBlank @Size(max = 150) String businessName,
        @NotBlank @Size(max = 80) String businessType,
        @NotBlank @Size(max = 1000) String businessAddress,
        @Size(max = 5000) String businessDetail,
        @NotBlank String idCardKey,
        String businessRegistrationKey,
        @Size(max = 5) List<@NotBlank String> businessPhotoKeyList) {
}
