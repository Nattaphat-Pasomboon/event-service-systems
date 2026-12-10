package com.event.backend.modules.booking.dto;

import com.event.backend.modules.event.dto.CancellationPolicyRule;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * id ใช้กับ POST /bookings/{id}/submit และ DELETE /bookings/{id}/hold เท่านั้น
 * cancellationPolicy ส่งมาให้แสดงก่อนผู้ค้ากดส่งคำขอ
 */
public record BoothHoldView(UUID id, UUID boothId, String boothCode, String zoneName, BigDecimal price,
                            LocalDateTime expiresAt,
                            List<CancellationPolicyRule> cancellationPolicy) {
}
