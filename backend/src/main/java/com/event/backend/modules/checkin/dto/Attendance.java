package com.event.backend.modules.checkin.dto;

import java.util.List;

/** noShow คือจำนวนที่ถูกมาร์คไม่เข้าร่วม total คือการจองที่ชำระเงินแล้วทั้งหมดของงาน (ผู้ที่ต้องมา) */
public record Attendance(int checkedIn, int noShow, int total, List<AttendanceItem> itemList) {
}
