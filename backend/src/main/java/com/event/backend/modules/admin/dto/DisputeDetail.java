package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.TransactionCase;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * hasRefundSlip บอกว่ามีสลิปให้ขอลิงก์ที่ GET /admin/disputes/{id}/evidence-url
 * resolutionNote คือเหตุผลของการเปลี่ยนสถานะครั้งล่าสุด ครั้งก่อนหน้าอยู่ใน audit_log
 */
public record DisputeDetail(UUID id, String code, TransactionCase.Type type, TransactionCase.Status status,
                            TransactionSummary.Party organizer, TransactionSummary.Party vendor, BigDecimal amount,
                            LocalDateTime refundDueAt, LocalDateTime createdAt, boolean hasRefundSlip,
                            String resolutionNote, UUID suspensionId, String closedByName, LocalDateTime closedAt,
                            List<Note> noteList) {

    /** authorName เป็น null เมื่อระบบเป็นผู้บันทึก */
    public record Note(String authorName, String detail, LocalDateTime createdAt) {
    }

    public static DisputeDetail from(TransactionCase found) {
        return new DisputeDetail(found.getId(), found.getCode(), found.getType(), found.getStatus(),
                TransactionSummary.Party.from(found.getOrganizer()),
                TransactionSummary.Party.from(found.getVendor()), found.getAmount(), found.getRefundDueAt(),
                found.getCreatedAt(), found.getEvidenceKey() != null, found.getResolutionNote(),
                found.getSuspension() == null ? null : found.getSuspension().getId(),
                found.getClosedBy() == null ? null : found.getClosedBy().getDisplayName(), found.getClosedAt(),
                found.getNoteList().stream()
                        .map(note -> new Note(note.getAuthor() == null ? null : note.getAuthor().getDisplayName(),
                                note.getDetail(), note.getCreatedAt()))
                        .toList());
    }
}
