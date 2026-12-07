package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.EventApprovalRequest;
import com.event.backend.modules.admin.dto.EventApprovalResponse;
import com.event.backend.modules.admin.service.EventDecisionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class EventApprovalController {

    private final EventDecisionService eventDecisionService;

    /** เส้นทางไม่ขึ้นต้นด้วย /admin จึงจำกัดสิทธิ์ ADMIN ใน SecurityConfig แยกต่างหาก */
    @PatchMapping("/events/{id}/approval")
    public ApiResponse<EventApprovalResponse> decide(@AuthenticationPrincipal UUID adminId,
                                                     @PathVariable UUID id,
                                                     @Valid @RequestBody EventApprovalRequest decision) {
        return ApiResponse.ok(eventDecisionService.decide(adminId, id, decision));
    }
}
