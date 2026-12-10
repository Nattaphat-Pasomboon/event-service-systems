package com.event.backend.modules.invoice.service;

/** แจ้งผู้จัดงานว่าช่องทางรับเงินถูกเปลี่ยน */
public record PaymentChannelNotice(String recipientEmail, String recipientName, String change) {
}
