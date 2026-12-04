package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.OrganizerRequestPage;
import com.event.backend.modules.admin.service.AdminOrganizerRequestService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminOrganizerRequestController {

    private final AdminOrganizerRequestService adminOrganizerRequestService;

    @GetMapping("/admin/organizer-requests")
    public ApiResponse<OrganizerRequestPage> list(@RequestParam(defaultValue = "pending") String status,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(adminOrganizerRequestService.list(status, page, size));
    }
}
