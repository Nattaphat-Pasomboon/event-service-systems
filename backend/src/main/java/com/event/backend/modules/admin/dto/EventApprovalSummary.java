package com.event.backend.modules.admin.dto;

import com.event.backend.modules.event.entity.Event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * id คือ id ของ Event ส่วน organizerName กับ bookingMode เป็น null ได้ถ้า Event ยังไม่มีค่า
 * remainingBusinessDay เป็น 0 ได้แม้เลยกำหนดแล้ว (เช่น ครบวันศุกร์ ดูวันเสาร์) จึงให้ใช้ overdue ตัดสินว่าเลยกำหนด
 */
public record EventApprovalSummary(UUID id, String code, String name, String organizerName,
                                   Event.BookingMode bookingMode, Event.Status status,
                                   LocalDateTime submittedAt, LocalDateTime reviewDueAt,
                                   int remainingBusinessDay, boolean overdue) {
}
