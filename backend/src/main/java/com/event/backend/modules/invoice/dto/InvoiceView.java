package com.event.backend.modules.invoice.dto;

import com.event.backend.modules.invoice.entity.Invoice;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** vatRate เป็นเปอร์เซ็นต์ และเป็น 0 เมื่อผู้จัดงานไม่จด VAT ส่วน sellerTaxId มีเมื่อจด VAT */
public record InvoiceView(UUID id, String number, UUID bookingId, String eventCode, String zoneName,
                          String boothCode, String vendorName, Invoice.IssuedBy issuedBy,
                          LocalDateTime issuedAt, LocalDateTime dueAt, BigDecimal subtotal, BigDecimal vatRate,
                          BigDecimal vatAmount, BigDecimal total, boolean sellerVatRegistered,
                          String sellerTaxId) {
}
