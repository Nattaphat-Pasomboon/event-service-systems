package com.event.backend.modules.auth.dto;

import com.event.backend.modules.user.entity.UserAccount;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotNull Role role,
        @NotBlank @Email @Size(max = 150) String email,
        // จำกัดเป็น ASCII เพราะ BCrypt รับได้ไม่เกิน 72 byte
        @NotBlank @Size(min = 8, max = 72) @Pattern(regexp = "[\\x21-\\x7E]+") String password,
        @NotBlank @Size(max = 100) String displayName,
        @NotBlank @Size(max = 20) String phone,
        // บังคับเฉพาะ VENDOR ตรวจใน service
        @Size(max = 150) String shopName) {

    // แยกจาก UserAccount.Role เพื่อไม่ให้สมัครเป็น ADMIN ผ่าน API ได้
    public enum Role {
        VENDOR(UserAccount.Role.VENDOR),
        ORGANIZER(UserAccount.Role.ORGANIZER);

        private final UserAccount.Role accountRole;

        Role(UserAccount.Role accountRole) {
            this.accountRole = accountRole;
        }

        public UserAccount.Role accountRole() {
            return accountRole;
        }
    }
}
