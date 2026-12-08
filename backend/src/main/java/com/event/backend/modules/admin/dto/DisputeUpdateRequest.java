package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.TransactionCase;
import jakarta.validation.constraints.Size;

/** note คือบันทึกการติดต่อ ส่วน status กับ reason ต้องมาคู่กัน ส่งอย่างใดอย่างหนึ่งหรือทั้งสองชุดก็ได้ */
public record DisputeUpdateRequest(@Size(max = 2000) String note,
                                   TransactionCase.Status status,
                                   @Size(max = 2000) String reason) {
}
