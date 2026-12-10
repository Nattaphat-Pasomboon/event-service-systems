package com.event.backend.modules.event.dto;

import com.event.backend.modules.event.entity.Event;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Draft ต้องมีแค่ชื่อ ช่องที่เหลือเติมทีหลังได้ ความครบถ้วนตรวจตอนส่งตรวจ imageKey มาจาก POST /files */
public record EventCreate(
        @NotBlank @Size(max = 150) String name,
        @Size(max = 5000) String description,
        @Size(max = 255) String location,
        LocalDate startDate,
        LocalDate endDate,
        String imageKey,
        Event.BookingMode mode,
        @Size(max = 10) List<@NotNull @Valid CancellationPolicyRule> cancellationPolicy,
        Event.InvoiceMode invoiceMode,
        LocalTime openTime,
        @Size(max = 100) String category) {

    public EventCreate(String name, String description, String location, LocalDate startDate, LocalDate endDate,
                       String imageKey, Event.BookingMode mode, List<CancellationPolicyRule> cancellationPolicy,
                       Event.InvoiceMode invoiceMode, LocalTime openTime) {
        this(name, description, location, startDate, endDate, imageKey, mode, cancellationPolicy, invoiceMode,
                openTime, null);
    }

    public EventCreate(String name, String description, String location, LocalDate startDate, LocalDate endDate,
                       String imageKey, Event.BookingMode mode, List<CancellationPolicyRule> cancellationPolicy,
                       Event.InvoiceMode invoiceMode) {
        this(name, description, location, startDate, endDate, imageKey, mode, cancellationPolicy, invoiceMode, null, null);
    }

    /** ไม่ระบุ invoiceMode ถือว่าออกใบแจ้งหนี้เอง (MANUAL) */
    public EventCreate(String name, String description, String location, LocalDate startDate, LocalDate endDate,
                       String imageKey, Event.BookingMode mode, List<CancellationPolicyRule> cancellationPolicy) {
        this(name, description, location, startDate, endDate, imageKey, mode, cancellationPolicy, null, null, null);
    }
}
