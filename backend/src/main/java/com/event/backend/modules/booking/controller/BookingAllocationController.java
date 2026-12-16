package com.event.backend.modules.booking.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.booking.dto.BookingAllocation;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.service.BookingAllocationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig และเช็กว่าเป็นเจ้าของ Event ใน service */
@RestController
@RequiredArgsConstructor
public class BookingAllocationController {

    private final BookingAllocationService bookingAllocationService;
    private final com.event.backend.modules.takeover.service.TakeoverService takeover;

    @PostMapping("/bookings/{id}/allocate")
    public ApiResponse<BookingView> allocate(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID id,
                                             @Valid @RequestBody BookingAllocation form) {
        return ApiResponse.ok(bookingAllocationService.allocate(takeover.actorForBooking(organizerId, id, "BOOKING_ALLOCATE"), id, form.boothId()));
    }
}
