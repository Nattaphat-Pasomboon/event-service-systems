package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.AppealDecisionRequest;
import com.event.backend.modules.admin.dto.AppealDecisionResponse;
import com.event.backend.modules.admin.dto.AppealDetail;
import com.event.backend.modules.admin.dto.AppealPage;
import com.event.backend.modules.admin.dto.DocumentUrlResponse;
import com.event.backend.modules.admin.service.AdminAppealService;
import com.event.backend.modules.admin.service.AppealAttachmentUrlService;
import com.event.backend.modules.admin.service.AppealDecisionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** เส้นทางไม่ขึ้นต้นด้วย /admin จึงจำกัดสิทธิ์ ADMIN ใน SecurityConfig แยกต่างหาก */
@RestController
@RequiredArgsConstructor
public class AppealController {

    private final AdminAppealService adminAppealService;
    private final AppealDecisionService appealDecisionService;
    private final AppealAttachmentUrlService appealAttachmentUrlService;

    @GetMapping("/appeals")
    public ApiResponse<AppealPage> list(@RequestParam(defaultValue = "pending") String status,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(adminAppealService.list(status, page, size));
    }

    @GetMapping("/appeals/{id}")
    public ApiResponse<AppealDetail> detail(@PathVariable UUID id) {
        return ApiResponse.ok(adminAppealService.detail(id));
    }

    @GetMapping("/appeals/{id}/attachment-url")
    public ApiResponse<DocumentUrlResponse> attachmentUrl(@AuthenticationPrincipal UUID adminId,
                                                          @PathVariable UUID id) {
        return ApiResponse.ok(appealAttachmentUrlService.issue(adminId, id));
    }

    @PatchMapping("/appeals/{id}")
    public ApiResponse<AppealDecisionResponse> decide(@AuthenticationPrincipal UUID adminId,
                                                      @PathVariable UUID id,
                                                      @Valid @RequestBody AppealDecisionRequest decision) {
        return ApiResponse.ok(appealDecisionService.decide(adminId, id, decision));
    }
}
