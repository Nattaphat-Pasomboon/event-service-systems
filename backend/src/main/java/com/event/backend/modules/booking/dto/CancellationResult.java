package com.event.backend.modules.booking.dto;

import com.event.backend.modules.booking.entity.Booking;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** refundId และ refundDueAt เป็น null เมื่อไม่มีเงินต้องคืน */
public record CancellationResult(UUID bookingId, Booking.Status bookingStatus, int refundPercent,
                                 BigDecimal refundAmount, UUID refundId, LocalDateTime refundDueAt) {
}
