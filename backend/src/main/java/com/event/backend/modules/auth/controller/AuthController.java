package com.event.backend.modules.auth.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.auth.dto.*;
import com.event.backend.modules.auth.service.AuthService;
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

    @PostMapping("/register/vendor")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TokenResponse> registerVendor(@Valid @RequestBody RegisterVendorRequest request) {
        return ApiResponse.ok(authService.registerVendor(request));
    }

    @PostMapping("/register/organizer")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TokenResponse> registerOrganizer(@Valid @RequestBody RegisterOrganizerRequest request) {
        return ApiResponse.ok(authService.registerOrganizer(request));
    }

    @PostMapping("/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ApiResponse<AccountResponse> me(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(authService.findAccount(userId));
    }
}
