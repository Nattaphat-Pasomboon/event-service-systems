package com.event.backend.modules.booking.dto;

import com.event.backend.modules.booking.entity.Booking;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** boothCode เป็น null ในโหมด B ที่ยังไม่ได้จัดสรร */
public record BookingView(UUID id, Booking.Status status, Vendor vendor, String productCategory,
                          String productDetail, String zoneName, BigDecimal price, String boothCode,
                          LocalDateTime submittedAt, LocalDateTime reviewDueAt, boolean overdue,
                          LocalDateTime decidedAt, String reason) {

    public record Vendor(String shopName, String contactName, String email, String phone) {
    }
}
