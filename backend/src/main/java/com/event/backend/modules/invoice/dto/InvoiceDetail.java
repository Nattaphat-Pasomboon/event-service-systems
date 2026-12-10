package com.event.backend.modules.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * ใบแจ้งหนี้ตามที่ผู้ค้าและผู้จัดงานเห็น subtotal คือค่าเช่า dueAt คือกำหนดชำระปัจจุบัน
 * paymentChannel มีเฉพาะตอน UNPAID กันโอนซ้ำหรือโอนให้รายการที่ยกเลิกแล้ว
 */
public record InvoiceDetail(UUID id, String number, UUID bookingId, String eventCode, String eventName,
                            String zoneName, String boothCode, String vendorName, String sellerName,
                            boolean sellerVatRegistered, String sellerTaxId, LocalDateTime issuedAt,
                            LocalDateTime dueAt, BigDecimal subtotal, BigDecimal vatRate, BigDecimal vatAmount,
                            BigDecimal total, BigDecimal paidAmount, BigDecimal remainingAmount,
                            InvoiceState state, PaymentChannel paymentChannel) {

    /** PENDING_REVIEW คือส่งสลิปแล้วรอผู้จัดงานตรวจ */
    public enum InvoiceState { UNPAID, PENDING_REVIEW, PAID, CANCELLED }

    /** ช่องทางที่ผู้จัดงานไม่ได้ตั้งเป็น null */
    public record PaymentChannel(Bank bank, PromptPay promptPay) {
    }

    public record Bank(String bankName, String accountName, String accountNumber) {
    }

    /** qrPayload ให้หน้าเว็บวาดเป็น QR ใส่ยอดค้างชำระไว้แล้ว */
    public record PromptPay(String id, String qrPayload) {
    }
}
