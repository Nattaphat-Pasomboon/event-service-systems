package com.event.backend.modules.admin.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * ผลตรวจ Event ถ้า decision เป็น REJECT (ส่งกลับเป็น Draft) ต้องระบุจุดที่ต้องแก้ (fixSection) และเหตุผล
 * ถ้าเป็น APPROVE ห้ามส่งทั้งสองค่า
 */
public record EventApprovalRequest(@NotNull Decision decision,
                                   @Size(max = 100) String fixSection,
                                   @Size(max = 2000) String reason) {

    public enum Decision { APPROVE, REJECT }
}
