package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.TransactionCase;
import jakarta.validation.constraints.Size;

/**
 * note คือบันทึกการติดต่อหรือหมายเหตุ
 * MONITORING และ ESCALATED ใช้ note เป็นเหตุผลได้ ถ้าส่ง reason มาด้วยจะใช้ reason
 * RESOLVED ต้องมี reason ส่วน ESCALATED ข้อความที่ใช้เป็นเหตุผลจะส่งถึงผู้จัดงานทางอีเมล
 */
public record DisputeUpdateRequest(@Size(max = 2000) String note,
                                   TransactionCase.Status status,
                                   @Size(max = 2000) String reason) {
}
