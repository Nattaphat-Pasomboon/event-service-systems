package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.DisputeDetail;
import com.event.backend.modules.admin.dto.DisputeUpdateRequest;
import com.event.backend.modules.admin.dto.DocumentUrlResponse;
import com.event.backend.modules.admin.service.AdminDisputeService;
import com.event.backend.modules.admin.service.DisputeEvidenceUrlService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/admin/disputes")
@RequiredArgsConstructor
public class AdminDisputeController {

    private final AdminDisputeService adminDisputeService;
    private final DisputeEvidenceUrlService disputeEvidenceUrlService;

    @GetMapping("/{id}")
    public ApiResponse<DisputeDetail> detail(@PathVariable UUID id) {
        return ApiResponse.ok(adminDisputeService.detail(id));
    }

    @GetMapping("/{id}/evidence-url")
    public ApiResponse<DocumentUrlResponse> evidenceUrl(@AuthenticationPrincipal UUID adminId,
                                                        @PathVariable UUID id) {
        return ApiResponse.ok(disputeEvidenceUrlService.issue(adminId, id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<DisputeDetail> update(@AuthenticationPrincipal UUID adminId, @PathVariable UUID id,
                                             @Valid @RequestBody DisputeUpdateRequest request) {
        return ApiResponse.ok(adminDisputeService.update(adminId, id, request));
    }
}
