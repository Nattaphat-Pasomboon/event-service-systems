package com.event.backend.modules.booking.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.booking.dto.CancelRequest;
import com.event.backend.modules.booking.dto.CancellationPreview;
import com.event.backend.modules.booking.dto.CancellationResult;
import com.event.backend.modules.booking.service.BookingCancellationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** จำกัดสิทธิ์ VENDOR ใน SecurityConfig และเช็กว่าเป็นเจ้าของการจองใน service */
@RestController
@RequiredArgsConstructor
public class BookingCancellationController {

    private final BookingCancellationService cancellationService;

    /** ดูยอดคืนก่อนกดยืนยัน */
    @GetMapping("/bookings/{id}/cancellation")
    public ApiResponse<CancellationPreview> preview(@AuthenticationPrincipal UUID vendorId, @PathVariable UUID id) {
        return ApiResponse.ok(cancellationService.preview(vendorId, id));
    }

    @PostMapping("/bookings/{id}/cancel")
    public ApiResponse<CancellationResult> cancel(@AuthenticationPrincipal UUID vendorId, @PathVariable UUID id,
                                                  @Valid @RequestBody CancelRequest form) {
        return ApiResponse.ok(cancellationService.cancel(vendorId, id, form.reason()));
    }
}
