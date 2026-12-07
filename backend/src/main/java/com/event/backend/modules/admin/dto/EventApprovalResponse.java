package com.event.backend.modules.admin.dto;

import com.event.backend.modules.event.entity.Event;

import java.time.LocalDateTime;
import java.util.UUID;

/** status คือสถานะใหม่ของ Event: OPEN เมื่ออนุมัติ หรือ DRAFT เมื่อส่งกลับ */
public record EventApprovalResponse(UUID id, String code, Event.Status status, LocalDateTime reviewedAt) {
}
