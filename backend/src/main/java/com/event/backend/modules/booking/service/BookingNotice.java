package com.event.backend.modules.booking.service;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.user.entity.UserAccount;

import java.time.LocalDate;

/**
 * เก็บค่าที่อีเมลต้องใช้ตั้งแต่อยู่ใน transaction เพราะส่งหลัง commit ซึ่งอ่าน entity ต่อไม่ได้
 * invoiceManual คือผู้จัดงานต้องออกใบแจ้งหนี้เอง ผู้ค้ายังไม่มีใบให้ชำระ
 */
public record BookingNotice(Type type, String recipientEmail, String recipientName, String eventName,
                            String eventCode, String zoneName, String reason, String vendorName,
                            LocalDate submittedDate, String boothCode, boolean invoiceManual) {

    public enum Type { APPROVED, REJECTED, AUTO_CANCELLED, REVIEW_OVERDUE, ALLOCATED }

    /** REVIEW_OVERDUE ส่งหาผู้จัดงาน ชนิดอื่นส่งหาผู้ค้า */
    static BookingNotice of(Type type, Booking booking) {
        UserAccount recipient = type == Type.REVIEW_OVERDUE
                ? booking.getEvent().getOrganizer()
                : booking.getVendor();
        return new BookingNotice(type,
                recipient == null ? null : recipient.getEmail(),
                recipient == null ? null : recipient.getDisplayName(),
                booking.getEvent().getName(), booking.getEvent().getCode(), booking.getZone().getName(),
                booking.getReason(), booking.getVendor().getDisplayName(),
                booking.getSubmittedAt().toLocalDate(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getEvent().getInvoiceMode() == Event.InvoiceMode.MANUAL);
    }
}
