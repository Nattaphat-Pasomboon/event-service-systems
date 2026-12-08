package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.UserHistory;
import com.event.backend.modules.admin.dto.UserPage;
import com.event.backend.modules.admin.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    /** q ค้นจากอีเมลหรือชื่อ role: ADMIN, ORGANIZER, VENDOR status: ACTIVE, SUSPENDED, BANNED
     * organizerStatus: PENDING, APPROVED, REJECTED (ไม่ระบุคือทั้งหมด) */
    @GetMapping("/admin/users")
    public ApiResponse<UserPage> list(@RequestParam(required = false) String q,
                                      @RequestParam(required = false) String role,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(required = false) String organizerStatus,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(adminUserService.list(q, role, status, organizerStatus, page, size));
    }

    @GetMapping("/admin/users/{id}/history")
    public ApiResponse<UserHistory> history(@PathVariable UUID id) {
        return ApiResponse.ok(adminUserService.history(id));
    }
}
