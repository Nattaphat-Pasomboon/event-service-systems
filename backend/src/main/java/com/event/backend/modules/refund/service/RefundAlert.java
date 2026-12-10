package com.event.backend.modules.refund.service;

/** อีเมลติดตามการคืนเงิน ประกอบข้อความตั้งแต่ยังอยู่ใน transaction */
public record RefundAlert(String recipientEmail, String recipientName, String title, String message) {
}
