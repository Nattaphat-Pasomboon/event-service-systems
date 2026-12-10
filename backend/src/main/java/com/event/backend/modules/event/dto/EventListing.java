package com.event.backend.modules.event.dto;

import com.event.backend.modules.event.entity.Event;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Event ที่เปิดรับจองตามที่คนทั่วไปเห็น cancellationPolicy ว่างคือผู้จัดงานไม่ได้กำหนดเงื่อนไขคืนเงิน */
public record EventListing(UUID id, String code, String name, String category, String location,
                           LocalDate startDate, LocalDate endDate, LocalTime openTime, String imageUrl,
                           Event.BookingMode mode, long totalBoothCount, long availableBoothCount,
                           List<CancellationPolicyRule> cancellationPolicy) {
}
