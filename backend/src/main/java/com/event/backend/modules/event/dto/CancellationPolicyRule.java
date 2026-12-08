package com.event.backend.modules.event.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** ยกเลิกก่อนวันเริ่มงานอย่างน้อย daysBefore วันปฏิทิน คืนเงิน refundPercent % ไม่เข้าข้อใดเลยคือไม่คืน */
public record CancellationPolicyRule(
        @NotNull @Min(0) @Max(365) Integer daysBefore,
        @NotNull @Min(0) @Max(100) Integer refundPercent) {
}
