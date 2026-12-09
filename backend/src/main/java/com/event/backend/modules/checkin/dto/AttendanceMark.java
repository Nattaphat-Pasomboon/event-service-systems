package com.event.backend.modules.checkin.dto;

import com.event.backend.modules.booking.entity.Booking;
import jakarta.validation.constraints.NotNull;

/** ATTENDED เช็คอินให้ NO_SHOW มาร์คว่าไม่มา EXCUSED ไม่มาแต่มีเหตุผลที่ยอมรับ ไม่นับโทษ */
public record AttendanceMark(@NotNull Booking.Attendance status) {
}
