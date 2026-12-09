package com.event.backend.modules.payment.dto;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.payment.entity.Payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * paidAmount คือยอดที่ผู้จัดงานรับรองแล้วของใบแจ้งหนี้นี้ทุกสลิปรวมกัน
 * payDueAt คือกำหนดที่ผู้ค้าต้องชำระส่วนที่เหลือ มีเฉพาะการจองที่ยังรอชำระเงิน
 */
public record PaymentView(UUID id, UUID invoiceId, String invoiceNumber, UUID bookingId, String eventCode,
                          String zoneName, String boothCode, String vendorName, int attemptNo,
                          BigDecimal amount, BigDecimal verifiedAmount, Payment.Status status,
                          LocalDateTime submittedAt, LocalDateTime reviewedAt, String rejectReason,
                          BigDecimal invoiceTotal, BigDecimal paidAmount, BigDecimal remainingAmount,
                          LocalDateTime payDueAt, Booking.Status bookingStatus) {
}
