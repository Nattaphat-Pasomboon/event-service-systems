package com.event.backend.modules.checkin.dto;

import com.event.backend.modules.booking.entity.Booking;

import java.time.LocalDateTime;
import java.util.UUID;

public record AttendanceItem(UUID bookingId, String vendorName, String zoneName, String boothCode,
                             String productCategory, boolean checkedIn, LocalDateTime checkedInAt,
                             Booking.Attendance status) {
}
