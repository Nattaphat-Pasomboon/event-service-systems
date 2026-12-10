package com.event.backend.modules.event.dto;

import com.event.backend.modules.event.entity.Event;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** ช่องที่ไม่ส่งหรือเป็น null คงค่าเดิม ส่งข้อความว่างเพื่อล้าง description, location หรือ imageKey
 * cancellationPolicy ที่ส่งมาแทนของเดิมทั้งชุด รายการว่างคือล้างเงื่อนไข */
public record EventUpdate(
        @Pattern(regexp = "(?s).*\\S.*", message = "ต้องไม่เว้นว่าง") @Size(max = 150) String name,
        @Size(max = 5000) String description,
        @Size(max = 255) String location,
        LocalDate startDate,
        LocalDate endDate,
        String imageKey,
        Event.BookingMode mode,
        @Size(max = 10) List<@NotNull @Valid CancellationPolicyRule> cancellationPolicy,
        Event.InvoiceMode invoiceMode,
        LocalTime openTime,
        // ไม่ส่งคงค่าเดิม ส่งว่างคือล้าง
        @Size(max = 100) String category) {

    public EventUpdate(String name, String description, String location, LocalDate startDate, LocalDate endDate,
                       String imageKey, Event.BookingMode mode, List<CancellationPolicyRule> cancellationPolicy,
                       Event.InvoiceMode invoiceMode, LocalTime openTime) {
        this(name, description, location, startDate, endDate, imageKey, mode, cancellationPolicy, invoiceMode,
                openTime, null);
    }

    public EventUpdate(String name, String description, String location, LocalDate startDate, LocalDate endDate,
                       String imageKey, Event.BookingMode mode, List<CancellationPolicyRule> cancellationPolicy,
                       Event.InvoiceMode invoiceMode) {
        this(name, description, location, startDate, endDate, imageKey, mode, cancellationPolicy, invoiceMode, null, null);
    }

    public EventUpdate(String name, String description, String location, LocalDate startDate, LocalDate endDate,
                       String imageKey, Event.BookingMode mode, List<CancellationPolicyRule> cancellationPolicy) {
        this(name, description, location, startDate, endDate, imageKey, mode, cancellationPolicy, null, null, null);
    }
}
