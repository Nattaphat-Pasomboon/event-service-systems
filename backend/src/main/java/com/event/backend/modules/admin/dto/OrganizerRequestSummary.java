package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.OrganizerRequest;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * remainingBusinessDay เป็น null เมื่อคำขอพิจารณาแล้ว ติดลบตามจำนวนวันทำการที่เลยมา
 * และยังเป็น 0 ได้ทั้งที่เลยกำหนดแล้ว (เช่น ครบวันศุกร์ ดูวันเสาร์) จึงให้ใช้ overdue ตัดสินว่าเลยกำหนด
 */
public record OrganizerRequestSummary(UUID id, String code, String applicantName, LocalDateTime submittedAt,
                                      LocalDateTime reviewDueAt, Integer remainingBusinessDay, boolean overdue,
                                      OrganizerRequest.Status status) {
}
