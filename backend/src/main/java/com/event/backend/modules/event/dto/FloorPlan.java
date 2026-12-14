package com.event.backend.modules.event.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record FloorPlan(UUID eventId, List<Booth> boothList) {

    /** RESERVED คือมีคนกำลังทำรายการหรือรอชำระ BOOKED คือชำระแล้ว UNAVAILABLE คือไม่เปิดให้จอง */
    public enum BoothState { AVAILABLE, RESERVED, BOOKED, UNAVAILABLE }

    /** state เป็น null เมื่อมุมมองสาธารณะของงานโหมด B และบูธนั้นยังไม่ถูกจัดสรร shopName มีเฉพาะบูธที่ BOOKED */
    public record Booth(UUID id, String code, UUID zoneId, String zoneName, BigDecimal price,
                        BigDecimal widthM, BigDecimal depthM, Integer posX, Integer posY,
                        BoothState state, String shopName) {
    }
}
