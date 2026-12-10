package com.event.backend.modules.auth.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.auth.dto.AccountResponse;
import com.event.backend.modules.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** บัญชีของผู้ที่ล็อกอินอยู่ ข้อมูลเดียวกับ GET /auth/me */
@RestController
@RequiredArgsConstructor
public class MeController {

    private final AuthService authService;

    @GetMapping("/me")
    public ApiResponse<AccountResponse> me(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(authService.findAccount(userId));
    }
}
