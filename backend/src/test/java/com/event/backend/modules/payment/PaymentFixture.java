package com.event.backend.modules.payment;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.user.entity.UserAccount;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public final class PaymentFixture {

    /** ขึ้นต้นด้วย signature ของ PNG ซึ่งพอให้ DocumentFileType จำได้ */
    public static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
    public static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '4'};

    private PaymentFixture() {
    }

    /** ใบแจ้งหนี้ยอด 1500.00 (ไม่มี VAT) ของการจองนี้ */
    public static Invoice invoiceOf(Booking booking, LocalDateTime dueAt) {
        Invoice invoice = new Invoice();
        invoice.setId(UUID.randomUUID());
        invoice.setNumber("INV-2026-0001");
        invoice.setBooking(booking);
        invoice.setIssuedBy(Invoice.IssuedBy.ORGANIZER);
        invoice.setIssuedAt(dueAt.minusDays(3));
        invoice.setDueAt(dueAt);
        invoice.setSubtotal(new BigDecimal("1500.00"));
        invoice.setVatRate(BigDecimal.ZERO.setScale(2));
        invoice.setVatAmount(BigDecimal.ZERO.setScale(2));
        invoice.setTotal(new BigDecimal("1500.00"));
        return invoice;
    }

    public static Payment pending(Invoice invoice, int attemptNo, String amount, LocalDateTime submittedAt) {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setInvoice(invoice);
        payment.setAttemptNo(attemptNo);
        payment.setAmount(new BigDecimal(amount));
        payment.setSlipKey("payment-slip/" + invoice.getId() + "/" + UUID.randomUUID() + ".png");
        payment.setSubmittedAt(submittedAt);
        return payment;
    }

    /** สลิปที่ถูกปฏิเสธ verified คือยอดที่ผู้จัดงานรับรองไว้ */
    public static Payment rejected(Invoice invoice, int attemptNo, String amount, String verified,
                                   LocalDateTime reviewedAt, UserAccount reviewer) {
        Payment payment = pending(invoice, attemptNo, amount, reviewedAt.minusHours(1));
        payment.setStatus(Payment.Status.REJECTED);
        payment.setVerifiedAmount(new BigDecimal(verified));
        payment.setReviewedAt(reviewedAt);
        payment.setReviewedBy(reviewer);
        payment.setRejectReason("ยอดไม่ครบ");
        return payment;
    }
}
