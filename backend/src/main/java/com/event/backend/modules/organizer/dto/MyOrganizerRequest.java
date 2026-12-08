package com.event.backend.modules.organizer.dto;

import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * คำขอล่าสุดในมุมของผู้สมัคร ไม่มีเช็คลิสต์และชื่อผู้ตรวจซึ่งเป็นข้อมูลภายใน
 * remainingBusinessDay มีเฉพาะตอนรอตรวจ ส่วน rejectTopic และ rejectDetail มีเฉพาะตอนถูกปฏิเสธ
 * ข้อมูลที่กรอกและ fileKey ส่งกลับไว้ให้แก้แล้วยื่นใหม่ได้โดยไม่ต้องอัปโหลดไฟล์เดิมซ้ำ
 */
public record MyOrganizerRequest(UUID id, String code, OrganizerRequest.Status status, Step currentStep,
                                 LocalDateTime submittedAt, LocalDateTime reviewDueAt, Integer remainingBusinessDay,
                                 boolean overdue, LocalDateTime reviewedAt, String rejectTopic, String rejectDetail,
                                 String contactName, String contactEmail, String contactPhone,
                                 String businessName, String businessType, String businessAddress,
                                 String businessDetail, List<Document> documentList) {

    /** ยื่นคำขอแล้วจะอยู่ที่ REVIEW (Admin ตรวจเอกสาร) จนกว่าจะมีผล จึงเป็น RESULT */
    public enum Step { REVIEW, RESULT }

    public record Document(OrganizerDocument.Type type, String fileKey, LocalDateTime uploadedAt) {
    }
}
