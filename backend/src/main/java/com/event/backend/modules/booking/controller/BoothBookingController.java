package com.event.backend.modules.booking.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.booking.dto.BookingSubmit;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.dto.BoothHoldRequest;
import com.event.backend.modules.booking.dto.BoothHoldView;
import com.event.backend.modules.booking.service.BoothBookingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class BoothBookingController {

    private final BoothBookingService boothBookingService;

    @PostMapping("/events/{eventId}/bookings")
    public ApiResponse<BoothHoldView> hold(@AuthenticationPrincipal UUID vendorId, @PathVariable UUID eventId,
                                           @Valid @RequestBody BoothHoldRequest request) {
        return ApiResponse.ok(boothBookingService.hold(vendorId, eventId, request.boothId()));
    }

    @GetMapping("/events/{eventId}/bookings/hold")
    public ApiResponse<BoothHoldView> current(@AuthenticationPrincipal UUID vendorId, @PathVariable UUID eventId) {
        return ApiResponse.ok(boothBookingService.current(vendorId, eventId));
    }

    @DeleteMapping("/bookings/{id}/hold")
    public ApiResponse<Void> release(@AuthenticationPrincipal UUID vendorId, @PathVariable UUID id) {
        boothBookingService.release(vendorId, id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/bookings/{id}/submit")
    public ApiResponse<BookingView> submit(@AuthenticationPrincipal UUID vendorId, @PathVariable UUID id,
                                           @Valid @RequestBody BookingSubmit request) {
        return ApiResponse.ok(boothBookingService.submit(vendorId, id, request));
    }
}
