package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * hasAttachment บอกว่ามีเอกสารแนบให้ขอลิงก์ที่ GET /appeals/{id}/attachment-url
 * suspension.liftedAt ไม่เป็น null เมื่อการระงับที่อุทธรณ์ถูกปิดไปแล้ว (เปิดใช้งาน หรือเปลี่ยนเป็นถาวร)
 */
public record AppealDetail(UUID id, String code, Appeal.Status status, String message, boolean hasAttachment,
                           LocalDateTime createdAt, String decisionNote, String decidedByName,
                           LocalDateTime decidedAt, UserSummary user, Suspension suspension,
                           List<Attachment> attachmentList) {

    public record Attachment(UUID id, LocalDateTime uploadedAt) {
    }

    public record Suspension(AccountSuspension.Type type, String reason, String suspendedByName,
                             LocalDateTime suspendedAt, LocalDateTime liftedAt) {
    }
}
