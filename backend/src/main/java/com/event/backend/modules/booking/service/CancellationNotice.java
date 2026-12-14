package com.event.backend.modules.booking.service;

import com.event.backend.modules.booking.entity.Booking;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** VENDOR_CONFIRMED ส่งหาผู้ค้า ORGANIZER_NOTIFIED ส่งหาผู้จัดงาน refundAmount เป็น null เมื่อไม่มีเงินคืน */
public record CancellationNotice(Type type, String recipientEmail, String recipientName, String eventName,
                                 String eventCode, String zoneName, String boothCode, String vendorName,
                                 BigDecimal refundAmount, LocalDateTime refundDueAt, String reason) {

    public enum Type { VENDOR_CONFIRMED, ORGANIZER_NOTIFIED }

    static CancellationNotice of(Type type, Booking booking, BigDecimal refundAmount, LocalDateTime refundDueAt,
                                 String reason) {
        var recipient = type == Type.VENDOR_CONFIRMED ? booking.getVendor() : booking.getEvent().getOrganizer();
        return new CancellationNotice(type, recipient == null ? null : recipient.getEmail(),
                recipient == null ? null : recipient.getDisplayName(), booking.getEvent().getName(),
                booking.getEvent().getCode(), booking.getZone().getName(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getVendor().getDisplayName(), refundAmount, refundDueAt, reason);
    }
}
