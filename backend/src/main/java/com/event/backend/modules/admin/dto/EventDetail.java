package com.event.backend.modules.admin.dto;

import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * รายละเอียด Event สำหรับผู้ดูแลระบบตรวจก่อนตัดสิน ส่วนที่ Event ยังไม่มีค่าเป็น null หรือรายการว่าง
 * review เป็น null ถ้า Event ไม่เคยถูกส่งตรวจ ส่วน imageUrl เป็นลิงก์อายุสั้นของรูปปก
 */
public record EventDetail(UUID id, String code, String name, String organizerName,
                          Event.BookingMode bookingMode, Event.Status status,
                          String description, String location, LocalDate startDate, LocalDate endDate,
                          String imageUrl, String category,
                          int boothCount, List<Zone> zoneList, List<Booth> boothList,
                          List<CancellationRule> cancellationRuleList,
                          Review review, List<CheckItem> checklist, int passedCount, int checkedTotal) {

    /** boothCount คือจำนวนบูธในโซน ส่วน price คือค่าเช่าต่อบูธ */
    public record Zone(UUID id, String name, BigDecimal price, int boothCount) {
    }

    public record Booth(String code, String zoneName, BigDecimal widthM, BigDecimal depthM,
                        BigDecimal price, Integer posX, Integer posY, EventBooth.Status status) {
    }

    public record CancellationRule(int daysBefore, int refundPercent) {
    }

    public record Review(LocalDateTime submittedAt, LocalDateTime reviewDueAt,
                         int remainingBusinessDay, boolean overdue) {
    }

    /** ระบบตรวจข้อมูลที่ต้องมีให้ครบก่อนตัดสิน passed เป็น false เมื่อข้อมูลส่วนนั้นยังไม่ครบ */
    public record CheckItem(String key, String label, boolean passed) {
    }
}
