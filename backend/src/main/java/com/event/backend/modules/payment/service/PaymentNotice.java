package com.event.backend.modules.payment.service;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.user.entity.UserAccount;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** ค่าที่อีเมลต้องใช้ เก็บตั้งแต่ยังอยู่ใน transaction เพราะส่งหลัง commit ซึ่งอ่าน entity ต่อไม่ได้ */
public record PaymentNotice(Type type, String recipientEmail, String recipientName, String eventName,
                            String eventCode, String zoneName, String boothCode, String vendorName,
                            int attemptNo, BigDecimal amount, BigDecimal remaining, LocalDateTime payDueAt,
                            String reason, String checkinToken) {

    /** SLIP_SUBMITTED ส่งหาผู้จัดงาน ที่เหลือส่งหาผู้ค้า */
    public enum Type { SLIP_SUBMITTED, CONFIRMED, REJECTED, CANCELLED, EXPIRED }

    static PaymentNotice submitted(Booking booking, Payment payment) {
        return of(Type.SLIP_SUBMITTED, booking, booking.getEvent().getOrganizer(), payment.getAttemptNo(),
                payment.getAmount(), null, null, "", "");
    }

    static PaymentNotice confirmed(Booking booking, Payment payment) {
        return confirmed(booking, payment, "");
    }

    /** checkinToken คือรหัสเช็คอินที่ผู้ค้าใช้สร้าง QR ว่างได้ */
    static PaymentNotice confirmed(Booking booking, Payment payment, String checkinToken) {
        return confirmed(booking, payment, checkinToken, null);
    }

    /** refund คือรายการคืนส่วนที่โอนเกิน ว่างได้ ถ้ามีจะใส่ยอดใน remaining และกำหนดโอนใน payDueAt */
    static PaymentNotice confirmed(Booking booking, Payment payment, String checkinToken, Refund refund) {
        return of(Type.CONFIRMED, booking, booking.getVendor(), payment.getAttemptNo(),
                payment.getVerifiedAmount(), refund == null ? null : refund.getAmount(),
                refund == null ? null : refund.getDueAt(), "", checkinToken);
    }

    static PaymentNotice rejected(Booking booking, Payment payment, BigDecimal remaining, LocalDateTime payDueAt) {
        return of(Type.REJECTED, booking, booking.getVendor(), payment.getAttemptNo(), payment.getAmount(),
                remaining, payDueAt, payment.getRejectReason(), "");
    }

    /** detail คือรายละเอียดเพิ่มของอีเมล เช่นเหตุผลที่สลิปล่าสุดถูกปฏิเสธ ว่างได้ */
    static PaymentNotice cancelled(Booking booking, String detail) {
        return of(Type.CANCELLED, booking, booking.getVendor(), 0, null, null, null, detail, "");
    }

    /** refund คือรายการคืนเงินที่สร้างให้ยอดที่ผู้จัดงานรับรองแล้ว ว่างได้ ถ้ามีจะใส่ยอดและกำหนดโอนในอีเมล */
    static PaymentNotice expired(Booking booking, Refund refund) {
        return of(Type.EXPIRED, booking, booking.getVendor(), 0, refund == null ? null : refund.getAmount(), null,
                refund == null ? null : refund.getDueAt(), "", "");
    }

    private static PaymentNotice of(Type type, Booking booking, UserAccount recipient, int attemptNo,
                                    BigDecimal amount, BigDecimal remaining, LocalDateTime payDueAt, String reason,
                                    String checkinToken) {
        return new PaymentNotice(type, recipient == null ? null : recipient.getEmail(),
                recipient == null ? null : recipient.getDisplayName(), booking.getEvent().getName(),
                booking.getEvent().getCode(), booking.getZone().getName(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getVendor().getDisplayName(), attemptNo, amount, remaining, payDueAt,
                reason == null ? "" : reason, checkinToken);
    }
}
