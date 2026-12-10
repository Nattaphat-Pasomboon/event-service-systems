package com.event.backend.modules.event.dto;

import com.event.backend.modules.event.entity.Event;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** imageUrl เป็นลิงก์อายุสั้น ส่วน imageKey ใช้อ้างรูปเดิม */
public record OrganizerEvent(UUID id, String code, Event.Status status, String name, String description,
                             String location, LocalDate startDate, LocalDate endDate, String imageKey,
                             String imageUrl, Event.BookingMode mode,
                             List<CancellationPolicyRule> cancellationPolicy, Event.InvoiceMode invoiceMode,
                             LocalTime openTime, String category) {
}
