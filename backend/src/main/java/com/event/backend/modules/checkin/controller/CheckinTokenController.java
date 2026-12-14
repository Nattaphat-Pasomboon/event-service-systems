package com.event.backend.modules.checkin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.checkin.dto.CheckinTokenView;
import com.event.backend.modules.checkin.service.CheckinTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** จำกัดสิทธิ์ VENDOR ใน SecurityConfig และเช็กว่าเป็นเจ้าของการจองใน service */
@RestController
@RequiredArgsConstructor
public class CheckinTokenController {

    private final CheckinTokenService checkinTokenService;

    /** ออกรหัสใหม่ทุกครั้งที่เรียก รหัสเดิมใช้ไม่ได้ จึงเป็น POST */
    @PostMapping("/bookings/{id}/checkin-token")
    public ApiResponse<CheckinTokenView> issue(@AuthenticationPrincipal UUID vendorId, @PathVariable UUID id) {
        return ApiResponse.ok(checkinTokenService.issue(vendorId, id));
    }
}
