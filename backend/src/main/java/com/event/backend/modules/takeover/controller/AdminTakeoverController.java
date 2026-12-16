package com.event.backend.modules.takeover.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.takeover.dto.TakeoverView;
import com.event.backend.modules.takeover.service.TakeoverService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** เริ่มและเลิกดูแลงานแทน ใช้ได้เฉพาะ Admin (อยู่ใต้ /admin) ส่วนการจัดการงานใช้ endpoint ของผู้จัดงานเดิม */
@RestController
@RequiredArgsConstructor
public class AdminTakeoverController {

    private final TakeoverService takeoverService;

    @PostMapping("/admin/events/{id}/takeover")
    public ApiResponse<TakeoverView> start(@AuthenticationPrincipal UUID adminId, @PathVariable UUID id) {
        return ApiResponse.ok(takeoverService.start(adminId, id));
    }

    @DeleteMapping("/admin/events/{id}/takeover")
    public ApiResponse<Void> end(@AuthenticationPrincipal UUID adminId, @PathVariable UUID id) {
        takeoverService.end(adminId, id);
        return ApiResponse.ok(null);
    }
}
