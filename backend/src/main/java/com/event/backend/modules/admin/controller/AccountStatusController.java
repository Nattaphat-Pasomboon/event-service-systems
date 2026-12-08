package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.AccountStatusResponse;
import com.event.backend.modules.admin.dto.AccountSuspendRequest;
import com.event.backend.modules.admin.service.AccountStatusService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** เส้นทางไม่ขึ้นต้นด้วย /admin จึงจำกัดสิทธิ์ ADMIN ใน SecurityConfig แยกต่างหาก */
@RestController
@RequiredArgsConstructor
public class AccountStatusController {

    private final AccountStatusService accountStatusService;

    @PostMapping("/users/{id}/suspend")
    public ApiResponse<AccountStatusResponse> suspend(@AuthenticationPrincipal UUID adminId,
                                                      @PathVariable UUID id,
                                                      @Valid @RequestBody AccountSuspendRequest request) {
        return ApiResponse.ok(accountStatusService.suspend(adminId, id, request));
    }

    @PostMapping("/users/{id}/reactivate")
    public ApiResponse<AccountStatusResponse> reactivate(@AuthenticationPrincipal UUID adminId,
                                                         @PathVariable UUID id) {
        return ApiResponse.ok(accountStatusService.reactivate(adminId, id));
    }
}
