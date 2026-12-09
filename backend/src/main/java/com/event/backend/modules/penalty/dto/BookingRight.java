package com.event.backend.modules.penalty.dto;

import com.event.backend.modules.penalty.entity.VendorPenalty;

import java.time.LocalDateTime;

/** สิทธิ์จองปัจจุบันของผู้ค้า canBook false คือจองไม่ได้ตอนนี้ message บอกเหตุผล appeal คือคำขออุทธรณ์ล่าสุด */
public record BookingRight(boolean canBook, VendorPenalty.Status status, int noShowCount,
                           LocalDateTime bannedUntil, String message, BookingAppealView appeal) {
}
