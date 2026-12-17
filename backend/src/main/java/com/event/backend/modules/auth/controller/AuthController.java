package com.event.backend.modules.auth.controller;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.auth.dto.*;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.auth.service.LoginAttemptLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final LoginAttemptLimiter loginLimiter;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TokenResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.ok(authService.register(request));
    }

    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        // ที่อยู่ที่เชื่อมต่อจริง ไม่เชื่อ header ที่ผู้เรียกใส่เอง
        String email = AuthService.normalize(request.email());
        String address = http.getRemoteAddr();
        loginLimiter.reserve(email, address);
        try {
            TokenResponse token = authService.login(request);
            loginLimiter.succeeded(email, address);
            return ApiResponse.ok(token);
        } catch (BusinessException failure) {
            // รหัสผิดนับต่อ ข้อผิดพลาดอื่นไม่ใช่การเดารหัส คืนสิทธิ์
            if (failure.getStatus() != HttpStatus.UNAUTHORIZED) {
                loginLimiter.refund(email, address);
            }
            throw failure;
        } catch (RuntimeException failure) {
            loginLimiter.refund(email, address);
            throw failure;
        }
    }

    @GetMapping("/me")
    public ApiResponse<AccountResponse> me(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(authService.findAccount(userId));
    }
}
