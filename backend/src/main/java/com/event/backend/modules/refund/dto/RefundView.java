package com.event.backend.modules.refund.dto;

import com.event.backend.modules.refund.entity.Refund;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** overdue คือยังไม่คืนและเลย dueAt แล้ว hasSlip คือเปิดสลิปคืนเงินได้ note เป็น null เสมอในรายการของผู้ค้า */
public record RefundView(UUID id, UUID bookingId, UUID eventId, String eventName, String vendorName,
                         String zoneName, String boothCode, BigDecimal amount, BigDecimal unverifiedAmount,
                         Refund.Status status, LocalDateTime dueAt, boolean overdue, LocalDateTime refundedAt,
                         String note, boolean hasSlip, String complaint,
                         LocalDateTime complainedAt) {
}
