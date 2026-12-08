package com.event.backend.modules.booth.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** quota คือจำนวนบูธในโซนที่ไม่ได้ปิดใช้งาน */
public record OrganizerZone(UUID id, String name, BigDecimal price, int boothCount, int quota) {
}
