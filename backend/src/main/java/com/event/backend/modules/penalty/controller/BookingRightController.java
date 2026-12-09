package com.event.backend.modules.penalty.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.penalty.dto.BookingAppealForm;
import com.event.backend.modules.penalty.dto.BookingAppealView;
import com.event.backend.modules.penalty.dto.BookingRight;
import com.event.backend.modules.penalty.service.BookingAppealService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** ฝั่งผู้ค้า จำกัดสิทธิ์ VENDOR ใน SecurityConfig (/vendor/**) */
@RestController
@RequiredArgsConstructor
public class BookingRightController {

    private final BookingAppealService appealService;

    @GetMapping("/vendor/booking-right")
    public ApiResponse<BookingRight> right(@AuthenticationPrincipal UUID vendorId) {
        return ApiResponse.ok(appealService.myRight(vendorId));
    }

    @PostMapping("/vendor/booking-appeals")
    public ApiResponse<BookingAppealView> appeal(@AuthenticationPrincipal UUID vendorId,
                                                 @Valid @RequestBody BookingAppealForm form) {
        return ApiResponse.ok(appealService.submit(vendorId, form));
    }
}
