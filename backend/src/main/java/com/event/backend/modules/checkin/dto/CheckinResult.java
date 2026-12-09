package com.event.backend.modules.checkin.dto;

public record CheckinResult(AttendanceItem item, int checkedIn, int total) {
}
