package com.event.backend.modules.payment.service;

import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** กติกาคำนวณของการชำระเงิน แยกออกมาเพื่อให้ service กับ job ใช้ชุดเดียวกัน */
public final class PaymentRules {

    /** หลังสลิปถูกปฏิเสธ ผู้ค้าต้องมีเวลาโอนเพิ่มอย่างน้อยเท่านี้ */
    static final int RESUBMIT_BUSINESS_DAY = 1;

    /** สถานะ Event ที่ยังรับชำระได้ */
    public static final List<Event.Status> PAYABLE = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    private PaymentRules() {
    }

    /** ยอดที่ผู้จัดงานรับรองแล้วทุกสลิปรวมกัน สลิปที่ยังไม่ตรวจนับเป็น 0 */
    public static BigDecimal paid(Collection<Payment> payment) {
        return payment.stream()
                .map(Payment::getVerifiedAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    public static BigDecimal remaining(Invoice invoice, Collection<Payment> payment) {
        BigDecimal left = invoice.getTotal().subtract(paid(payment));
        return left.signum() < 0 ? BigDecimal.ZERO.setScale(2) : left;
    }

    /**
     * กำหนดชำระปัจจุบัน คือวันที่ช้ากว่าระหว่างกำหนดเดิมของใบแจ้งหนี้กับวันที่สลิปล่าสุดถูกปฏิเสธ + 1 วันทำการ
     * ใช้ผลปฏิเสธครั้งล่าสุดเท่านั้น ครั้งก่อน ๆ เลื่อนไปไกลสุดแค่ของตัวเอง ซึ่งไม่เกินครั้งล่าสุด
     */
    public static LocalDateTime payDueAt(Invoice invoice, Collection<Payment> payment) {
        LocalDateTime due = invoice.getDueAt();
        for (Payment item : payment) {
            if (item.getStatus() == Payment.Status.REJECTED && item.getReviewedAt() != null) {
                LocalDateTime extended = BusinessDay.add(item.getReviewedAt(), RESUBMIT_BUSINESS_DAY);
                if (extended.isAfter(due)) {
                    due = extended;
                }
            }
        }
        return due;
    }
}
