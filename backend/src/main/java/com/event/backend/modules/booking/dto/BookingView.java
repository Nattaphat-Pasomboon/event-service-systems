package com.event.backend.modules.booking.dto;

import com.event.backend.modules.booking.entity.Booking;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** boothCode เป็น null ในโหมด B ที่ยังไม่ได้จัดสรร และ preferredBoothList มีเฉพาะโหมด B */
public record BookingView(UUID id, Booking.Status status, Vendor vendor, String productCategory,
                          String productDetail, UUID zoneId, String zoneName, BigDecimal price, String boothCode,
                          List<PreferredBooth> preferredBoothList, LocalDateTime submittedAt,
                          LocalDateTime reviewDueAt, boolean overdue, LocalDateTime decidedAt, String reason) {

    public record Vendor(String shopName, String contactName, String email, String phone) {
    }

    /** available คือจัดให้ได้ตอนนี้: ยังไม่จัดสรรการจองนี้ บูธเปิดใช้งาน และไม่มีการจองอื่นถืออยู่ */
    public record PreferredBooth(UUID boothId, String code, boolean available) {
    }
}
