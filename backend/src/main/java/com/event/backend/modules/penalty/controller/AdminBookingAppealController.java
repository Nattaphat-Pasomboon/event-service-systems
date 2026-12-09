package com.event.backend.modules.penalty.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.penalty.dto.BookingAppealDecision;
import com.event.backend.modules.penalty.dto.BookingAppealPage;
import com.event.backend.modules.penalty.dto.BookingAppealView;
import com.event.backend.modules.penalty.entity.BookingAppeal;
import com.event.backend.modules.penalty.service.BookingAppealService;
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

/** จำกัดสิทธิ์ ADMIN ใน SecurityConfig (/admin/**) */
@RestController
@RequiredArgsConstructor
public class AdminBookingAppealController {

    private final BookingAppealService appealService;

    @GetMapping("/admin/booking-appeals")
    public ApiResponse<BookingAppealPage> list(@RequestParam(required = false) BookingAppeal.Status status,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(appealService.list(status, page, size));
    }

    @PatchMapping("/admin/booking-appeals/{id}")
    public ApiResponse<BookingAppealView> decide(@AuthenticationPrincipal UUID adminId, @PathVariable UUID id,
                                                 @Valid @RequestBody BookingAppealDecision form) {
        return ApiResponse.ok(appealService.decide(adminId, id, form));
    }
}
