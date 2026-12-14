package com.event.backend.modules.event.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * ร้านที่ยืนยันแล้ว (ชำระเงินแล้ว) พร้อมตำแหน่งในผัง boothId ตรงกับบูธใน GET /public/events/{id}/layout
 * ข้อมูลทั้งหมดเป็นข้อมูลร้านที่ผู้ค้าตั้งให้สาธารณะดู ไม่มีข้อมูลผู้ค้าหรือการเงิน
 */
public record PublicVendor(String shopName, String productCategory, String description, String imageUrl,
                           UUID boothId, String boothCode, UUID zoneId, String zoneName,
                           Integer posX, Integer posY, BigDecimal widthM, BigDecimal depthM) {
}
