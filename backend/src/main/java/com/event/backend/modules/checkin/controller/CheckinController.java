package com.event.backend.modules.checkin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.checkin.dto.Attendance;
import com.event.backend.modules.checkin.dto.AttendanceItem;
import com.event.backend.modules.checkin.dto.AttendanceMark;
import com.event.backend.modules.checkin.service.AttendanceService;
import com.event.backend.modules.checkin.dto.CheckinRequest;
import com.event.backend.modules.checkin.dto.CheckinResult;
import com.event.backend.modules.checkin.service.CheckinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig และเช็กว่าเป็นเจ้าของ Event ใน service */
@RestController
@RequiredArgsConstructor
public class CheckinController {

    private final CheckinService checkinService;
    private final AttendanceService attendanceService;
    private final com.event.backend.modules.takeover.service.TakeoverService takeover;

    @PostMapping("/events/{eventId}/checkin")
    public ApiResponse<CheckinResult> checkIn(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID eventId,
                                              @Valid @RequestBody CheckinRequest form) {
        return ApiResponse.ok(checkinService.checkIn(takeover.actorForEvent(organizerId, eventId, "CHECKIN"), eventId, form));
    }

    /** ผู้จัดงานแก้สถานะการเข้าร่วมของการจองหนึ่งรายการ (ATTENDED, NO_SHOW หรือ EXCUSED) */
    @PatchMapping("/events/{eventId}/attendance/{bookingId}")
    public ApiResponse<AttendanceItem> mark(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID eventId,
                                            @PathVariable UUID bookingId, @Valid @RequestBody AttendanceMark form) {
        return ApiResponse.ok(attendanceService.mark(takeover.actorForEvent(organizerId, eventId, "ATTENDANCE_MARK"), eventId, bookingId, form.status()));
    }

    @GetMapping("/events/{eventId}/attendance")
    public ApiResponse<Attendance> attendance(@AuthenticationPrincipal UUID organizerId,
                                              @PathVariable UUID eventId) {
        return ApiResponse.ok(checkinService.attendance(takeover.actorForEvent(organizerId, eventId, "ATTENDANCE_VIEW"), eventId));
    }
}
