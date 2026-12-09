package com.event.backend.modules.checkin.dto;

import java.util.List;

/** total คือการจองที่ชำระเงินแล้วทั้งหมดของงาน (ผู้ที่ต้องมา) */
public record Attendance(int checkedIn, int total, List<AttendanceItem> itemList) {
}
