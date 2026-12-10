package com.event.backend.modules.refund.dto;

import com.event.backend.modules.refund.entity.RefundHistory;

import java.time.LocalDateTime;

/** actorName เป็น null เมื่อระบบเป็นผู้บันทึก */
public record RefundHistoryView(RefundHistory.Action action, String actorName, String detail,
                                LocalDateTime createdAt) {
}
