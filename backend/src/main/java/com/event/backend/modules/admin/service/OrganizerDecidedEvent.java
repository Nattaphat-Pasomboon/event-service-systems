package com.event.backend.modules.admin.service;

import java.util.UUID;

/** แจ้งว่าพิจารณาคำขอแล้ว ส่งให้ตัวส่งอีเมลหลัง commit เท่านั้น userId คือบัญชีผู้สมัคร (อีเมลติดต่ออาจไม่ใช่อีเมลล็อกอิน) */
public record OrganizerDecidedEvent(String requestCode, String contactName, String contactEmail,
                                    String businessName, boolean approved, String rejectTopic,
                                    String rejectDetail, UUID userId) {
}
