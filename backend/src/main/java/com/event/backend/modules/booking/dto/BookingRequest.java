package com.event.backend.modules.booking.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * โหมด A ส่ง boothId เพื่อล็อกบูธ
 * โหมด B ส่ง zoneId, preferences (บูธที่อยากได้ เรียงจากมากสุด) และข้อมูลสินค้า เป็นคำขอจองทันที
 */
public record BookingRequest(UUID boothId,
                             UUID zoneId,
                             @Size(max = 3) List<@NotNull UUID> preferences,
                             @Size(max = 100) String productCategory,
                             @Size(max = 2000) String productDetail) {
}
