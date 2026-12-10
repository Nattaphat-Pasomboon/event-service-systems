package com.event.backend.modules.refund.service;

import com.event.backend.modules.booking.entity.Booking;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * ค่าที่อีเมลถึงผู้ค้าต้องใช้ เก็บตั้งแต่ยังอยู่ใน transaction
 * EVENT_CANCELLED: refundAmount เป็น null เมื่อไม่มีเงินต้องคืน unverifiedAmount คือส่วนที่ยังรอผู้จัดงานตรวจสลิป
 */
public record RefundNotice(Type type, String recipientEmail, String recipientName, String eventName,
                           String eventCode, String zoneName, String boothCode, BigDecimal refundAmount,
                           BigDecimal unverifiedAmount, LocalDateTime refundDueAt, String reason) {

    public enum Type { EVENT_CANCELLED, REFUNDED }

    public static RefundNotice of(Type type, Booking booking, BigDecimal refundAmount, BigDecimal unverifiedAmount,
                                  LocalDateTime refundDueAt, String reason) {
        return new RefundNotice(type, booking.getVendor().getEmail(), booking.getVendor().getDisplayName(),
                booking.getEvent().getName(), booking.getEvent().getCode(), booking.getZone().getName(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(), refundAmount,
                unverifiedAmount == null ? BigDecimal.ZERO : unverifiedAmount, refundDueAt,
                reason == null ? "" : reason);
    }
}
