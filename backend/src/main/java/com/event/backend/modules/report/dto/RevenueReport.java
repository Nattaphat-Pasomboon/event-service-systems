package com.event.backend.modules.report.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** ข้อมูลรายงานรายได้ที่ผ่านการคัดกรองสิทธิ์และช่วงเวลาแล้ว พร้อมให้ตัวเขียนไฟล์นำไปใช้ */
public record RevenueReport(String organizerName, String periodLabel, LocalDateTime generatedAt,
                            List<RevenueRow> rows, BigDecimal totalRent, BigDecimal totalPaid,
                            BigDecimal totalOutstanding) {

    /**
     * paidAt เป็น null ถ้ายังไม่มียอดที่ตรวจรับรอง cumulativePaid คือยอดรับแล้วสะสมตามลำดับแถว
     * space คือเลขบูธ หรือชื่อโซนถ้าโหมด B ยังไม่จัดสรรบูธ
     */
    public record RevenueRow(String eventName, String vendorName, String space, BigDecimal rent, BigDecimal paid,
                             BigDecimal outstanding, BigDecimal cumulativePaid, LocalDateTime paidAt,
                             String status) {
    }
}
