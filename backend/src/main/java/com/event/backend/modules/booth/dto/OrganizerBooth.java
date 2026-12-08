package com.event.backend.modules.booth.dto;

import com.event.backend.modules.event.entity.EventBooth;

import java.math.BigDecimal;
import java.util.UUID;

/** price มาจากโซน บูธในผังเก่าที่ยังไม่อยู่โซนใดจะเป็น null ทั้ง zoneId, zoneName และ price */
public record OrganizerBooth(UUID id, String code, UUID zoneId, String zoneName, BigDecimal price,
                             BigDecimal widthM, BigDecimal depthM, Integer posX, Integer posY,
                             EventBooth.Status status) {
}
