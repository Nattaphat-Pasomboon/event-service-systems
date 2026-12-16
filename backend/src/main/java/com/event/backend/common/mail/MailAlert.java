package com.event.backend.common.mail;

/** อีเมลแจ้งเตือนทั่วไปที่ job ส่งให้ผู้จัดงาน ผู้ค้า หรือ Admin ประกอบข้อความตั้งแต่ยังอยู่ใน transaction */
public record MailAlert(String recipientEmail, String recipientName, String title, String message) {
}
