package com.event.backend.modules.admin.service;

/** แจ้งว่าพิจารณาคำขอแล้ว ส่งให้ตัวส่งอีเมลหลัง commit เท่านั้น */
public record OrganizerDecidedEvent(String requestCode, String contactName, String contactEmail,
                                    String businessName, boolean approved, String rejectTopic,
                                    String rejectDetail) {
}
