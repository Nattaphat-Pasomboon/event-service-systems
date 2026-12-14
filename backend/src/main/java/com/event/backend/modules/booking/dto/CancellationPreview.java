package com.event.backend.modules.booking.dto;

import com.event.backend.modules.booking.entity.Booking;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * ยอดคืนที่ผู้ค้าจะได้ถ้ายกเลิกตอนนี้ ตัวเลขเปลี่ยนตามวันที่เรียก
 * ถ้า canCancel เป็น false ดูเหตุผลใน blockedReason ส่วน refundPercent กับ refundAmount ยังไม่มีความหมาย
 */
public record CancellationPreview(UUID bookingId, Booking.Status bookingStatus, LocalDate eventStartDate,
                                  Long daysBeforeEvent, int refundPercent, BigDecimal paidAmount,
                                  BigDecimal refundAmount, boolean canCancel, String blockedReason) {
}
