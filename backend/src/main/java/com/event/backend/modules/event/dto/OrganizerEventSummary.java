package com.event.backend.modules.event.dto;

import com.event.backend.modules.event.entity.Event;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** returned มีค่าเฉพาะ Draft ที่ Admin ส่งกลับ และหายเมื่อส่งตรวจใหม่ */
public record OrganizerEventSummary(UUID id, String code, String name, Event.BookingMode mode,
                                    LocalDate startDate, LocalDate endDate, Event.Status status,
                                    Returned returned) {

    public record Returned(String fixSection, String reason, LocalDateTime reviewedAt) {
    }
}
