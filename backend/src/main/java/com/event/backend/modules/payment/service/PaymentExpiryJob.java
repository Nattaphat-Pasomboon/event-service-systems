package com.event.backend.modules.payment.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.booking.service.BookingCancellationService;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.refund.entity.Refund;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * ยกเลิกการจองที่เลยกำหนดชำระเงินโดยไม่มีสลิปรอตรวจ
 * สลิปที่ส่งทันและยังรอตรวจ ห้ามยกเลิก เพราะผู้ค้าทำครบแล้ว ที่ค้างเป็นฝั่งผู้จัดงาน
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentExpiryJob {


    private final BookingRepository bookingRepository;
    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final BookingCancellationService cancellationService;
    private final TransactionOperations transaction;

    @Scheduled(cron = "${app.payment-expiry.cron}", zone = "Asia/Bangkok")
    public void run() {
        process(LocalDateTime.now(BackendApplication.TIME_ZONE));
    }

    void process(LocalDateTime now) {
        // กำหนดชำระจริงไม่เคยก่อนกำหนดของใบแจ้งหนี้ ใบที่ยังไม่ถึงกำหนดเดิมจึงไม่เข้าเงื่อนไขแน่นอน
        List<UUID> candidate = bookingRepository.findIdPaymentOverdue(Booking.Status.AWAITING_PAYMENT, PaymentRules.PAYABLE,
                Payment.Status.PENDING, now);
        for (UUID id : candidate) {
            try {
                // แยก transaction ต่อรายการ รายการที่พังไม่ลากรายการอื่น rollback ไปด้วย
                transaction.executeWithoutResult(status -> processOne(id, now));
            } catch (RuntimeException failure) {
                log.warn("Expiry of unpaid booking {} failed", id, failure);
            }
        }
    }

    private void processOne(UUID id, LocalDateTime now) {
        Booking booking = bookingRepository.findByIdForUpdate(id).orElse(null);
        // ผู้ค้าอาจส่งสลิปหรือผู้จัดงานอาจยืนยันไปแล้วระหว่างที่รอล็อก
        if (booking == null || booking.getStatus() != Booking.Status.AWAITING_PAYMENT
                || !PaymentRules.PAYABLE.contains(booking.getEvent().getStatus())) {
            return;
        }
        Invoice invoice = invoiceRepository.findByBooking_Id(id).orElse(null);
        if (invoice == null) {
            return;
        }
        List<Payment> history = paymentRepository.findByInvoice_IdOrderByAttemptNo(invoice.getId());
        if (history.stream().anyMatch(item -> item.getStatus() == Payment.Status.PENDING)) {
            return;
        }
        if (now.isAfter(PaymentRules.payDueAt(invoice, history))) {
            // ยอดที่ผู้จัดงานรับรองไว้แล้วบางส่วนต้องคืนตามเงื่อนไขของงาน ไม่ปล่อยให้เงินค้างโดยไม่มีรายการ
            Refund refund = cancellationService.refundExpired(booking, history, now);
            paymentService.expireUnpaid(booking, refund);
        }
    }
}
