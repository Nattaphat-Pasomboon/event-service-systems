package com.event.backend.modules.refund.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record RefundSlipResponse(UUID disputeId, String code, LocalDateTime uploadedAt) {
}
