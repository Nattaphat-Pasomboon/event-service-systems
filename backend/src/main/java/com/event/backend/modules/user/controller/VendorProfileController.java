package com.event.backend.modules.user.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.user.dto.VendorProfileUpdate;
import com.event.backend.modules.user.dto.VendorProfileView;
import com.event.backend.modules.user.service.VendorProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** สิทธิ์ VENDOR กำหนดใน SecurityConfig ที่ /vendor/** */
@RestController
@RequiredArgsConstructor
public class VendorProfileController {

    private final VendorProfileService vendorProfileService;

    @PutMapping("/vendor/profile")
    public ApiResponse<VendorProfileView> update(@AuthenticationPrincipal UUID vendorId,
                                                 @Valid @RequestBody VendorProfileUpdate request) {
        return ApiResponse.ok(vendorProfileService.update(vendorId, request));
    }
}
