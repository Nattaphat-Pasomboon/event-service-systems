package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.EventApprovalPage;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.service.AdminEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class AdminEventController {

    private final AdminEventService adminEventService;

    @GetMapping("/admin/events")
    public ApiResponse<EventApprovalPage> list(@RequestParam(defaultValue = "pending") String status,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(adminEventService.list(status, page, size));
    }

    @GetMapping("/admin/events/{id}")
    public ApiResponse<EventDetail> detail(@PathVariable UUID id) {
        return ApiResponse.ok(adminEventService.detail(id));
    }
}
