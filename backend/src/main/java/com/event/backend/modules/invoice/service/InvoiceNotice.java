package com.event.backend.modules.invoice.service;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.user.entity.UserAccount;

import java.math.BigDecimal;
import java.time.LocalDate;

/** ค่าที่อีเมลต้องใช้ เก็บตั้งแต่ยังอยู่ใน transaction เพราะส่งหลัง commit ซึ่งอ่าน entity ต่อไม่ได้ */
public record InvoiceNotice(Type type, String recipientEmail, String recipientName, String eventName,
                            String eventCode, String zoneName, String boothCode, String vendorName,
                            String invoiceNumber, BigDecimal total, LocalDate dueDate) {

    /** ISSUED ส่งหาผู้ค้า ส่วน OVERDUE ส่งหาผู้จัดงาน */
    public enum Type { ISSUED, OVERDUE }

    static InvoiceNotice issued(Invoice invoice) {
        Booking booking = invoice.getBooking();
        UserAccount vendor = booking.getVendor();
        return of(Type.ISSUED, booking, vendor, invoice.getNumber(), invoice.getTotal(),
                invoice.getDueAt().toLocalDate());
    }

    static InvoiceNotice overdue(Booking booking) {
        return of(Type.OVERDUE, booking, booking.getEvent().getOrganizer(), null, null, null);
    }

    private static InvoiceNotice of(Type type, Booking booking, UserAccount recipient, String number,
                                    BigDecimal total, LocalDate dueDate) {
        return new InvoiceNotice(type, recipient == null ? null : recipient.getEmail(),
                recipient == null ? null : recipient.getDisplayName(), booking.getEvent().getName(),
                booking.getEvent().getCode(), booking.getZone().getName(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getVendor().getDisplayName(), number, total, dueDate);
    }
}
