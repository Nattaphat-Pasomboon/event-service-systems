package com.event.backend.modules.booking.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.booking.dto.BookingDecision;
import com.event.backend.modules.booking.dto.BookingPage;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.service.BookingReviewService;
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

/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig และเช็กว่าเป็นเจ้าของ Event ใน service */
@RestController
@RequiredArgsConstructor
public class BookingReviewController {

    private final BookingReviewService bookingReviewService;
    private final com.event.backend.modules.takeover.service.TakeoverService takeover;

    @GetMapping("/events/{eventId}/bookings")
    public ApiResponse<BookingPage> list(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID eventId,
                                         @RequestParam(required = false) Booking.Status status,
                                         @RequestParam(defaultValue = "false") boolean unallocated,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(bookingReviewService.list(takeover.actorForEvent(organizerId, eventId, "BOOKING_LIST"), eventId, status, unallocated, page, size));
    }

    @PatchMapping("/bookings/{id}")
    public ApiResponse<BookingView> decide(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID id,
                                           @Valid @RequestBody BookingDecision form) {
        return ApiResponse.ok(bookingReviewService.decide(takeover.actorForBooking(organizerId, id, "BOOKING_DECIDE"), id, form));
    }
}
