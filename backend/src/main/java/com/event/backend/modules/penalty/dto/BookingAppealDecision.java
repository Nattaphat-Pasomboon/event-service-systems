package com.event.backend.modules.penalty.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** reason คือข้อความแจ้งผู้ค้า ต้องระบุทั้งกรณีรับและไม่รับ */
public record BookingAppealDecision(@NotNull Decision decision, @NotBlank @Size(max = 2000) String reason) {

    public enum Decision { ACCEPT, REJECT }
}
