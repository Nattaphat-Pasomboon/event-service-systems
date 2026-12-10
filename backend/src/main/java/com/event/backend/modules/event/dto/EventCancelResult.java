package com.event.backend.modules.event.dto;

import com.event.backend.modules.event.entity.Event;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** refundDueAt เป็น null เมื่อไม่มีรายการคืนเงิน */
public record EventCancelResult(UUID eventId, Event.Status status, LocalDateTime cancelledAt, int cancelledBooking,
                                int refundCount, BigDecimal refundTotal, LocalDateTime refundDueAt) {
}
