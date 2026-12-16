package com.event.backend.modules.dashboard.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.dashboard.dto.DashboardView;
import com.event.backend.modules.dashboard.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    /** สรุปตามบทบาทของผู้เรียก ทุกบทบาทที่ล็อกอินแล้วเรียกได้ */
    @GetMapping("/dashboard")
    public ApiResponse<DashboardView> dashboard(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(dashboardService.of(userId));
    }
}
