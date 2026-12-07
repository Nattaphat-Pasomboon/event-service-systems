package com.event.backend.modules.admin.service;

/** แจ้งว่าตรวจ Event แล้ว ส่งให้ตัวส่งอีเมลหลัง commit เท่านั้น fixSection และ reason เป็น null เมื่ออนุมัติ */
public record EventDecidedEvent(String eventCode, String eventName, String organizerName,
                                String organizerEmail, boolean approved, String fixSection, String reason) {
}
