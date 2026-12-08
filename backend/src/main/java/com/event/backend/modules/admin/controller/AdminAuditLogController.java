package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.AuditLogPage;
import com.event.backend.modules.admin.service.AdminAuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** อ่านอย่างเดียว ห้ามเพิ่ม endpoint ที่แก้หรือลบ audit log */
@RestController
@RequiredArgsConstructor
public class AdminAuditLogController {

    private final AdminAuditLogService adminAuditLogService;

    @GetMapping("/admin/audit-logs")
    public ApiResponse<AuditLogPage> auditLog(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(adminAuditLogService.list(actor, action, from, to, page, size));
    }
}
