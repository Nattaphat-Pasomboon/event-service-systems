package com.event.backend.modules.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterVendorRequest(
        @NotBlank @Email @Size(max = 150) String email,
        @NotBlank @Size(min = 8, max = 72) @Pattern(regexp = "[\\x21-\\x7E]+") String password,
        @NotBlank @Size(max = 100) String displayName,
        @NotBlank @Size(max = 20) String phone,
        @NotBlank @Size(max = 150) String shopName) {
}
