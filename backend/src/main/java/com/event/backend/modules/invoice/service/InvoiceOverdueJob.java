package com.event.backend.modules.invoice.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** เตือนผู้จัดงานที่ออกใบแจ้งหนี้ไม่ทัน 3 วันทำการ แล้วออกให้เมื่อพ้นอีก 1 วันทำการหลังเตือน */
@Slf4j
@Component
@RequiredArgsConstructor
public class InvoiceOverdueJob {

    private static final int WARNING_RETRY_BUSINESS_DAY = 3;
    private static final List<Event.Status> BILLABLE = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    private final BookingRepository bookingRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceService invoiceService;
    private final InvoiceMailer mailer;
    private final TransactionOperations transaction;

    @Scheduled(cron = "${app.invoice-overdue.cron}", zone = "Asia/Bangkok")
    public void run() {
        process(LocalDateTime.now(BackendApplication.TIME_ZONE));
    }

    void process(LocalDateTime now) {
        // วันทำการไม่สั้นกว่าวันปฏิทิน การจองที่พร้อมเรียกเก็บใหม่กว่านี้จึงยังไม่ถึงกำหนดแน่นอน
        List<UUID> candidate = bookingRepository.findIdInvoiceOverdue(Booking.Status.AWAITING_PAYMENT,
                BILLABLE, now.minusDays(Booking.INVOICE_BUSINESS_DAY));
        for (UUID id : candidate) {
            try {
                // แยก transaction ต่อรายการ รายการที่พังไม่ลากรายการอื่น rollback ไปด้วย
                transaction.executeWithoutResult(status -> processOne(id, now));
            } catch (RuntimeException failure) {
                log.warn("Overdue invoice of booking {} failed", id, failure);
            }
        }
    }

    private void processOne(UUID id, LocalDateTime now) {
        Booking booking = bookingRepository.findByIdForUpdate(id).orElse(null);
        // ผู้จัดงานอาจออกใบแจ้งหนี้ไปแล้วระหว่างที่รอล็อก
        if (booking == null || booking.getStatus() != Booking.Status.AWAITING_PAYMENT || booking.getBooth() == null
                || !BILLABLE.contains(booking.getEvent().getStatus())
                || invoiceRepository.existsByBooking_Id(id)) {
            return;
        }
        // งานจบแล้วแต่สถานะยังไม่ถูกปรับ ผู้จัดงานออกใบเองไม่ได้ ระบบก็ไม่ควรออกให้
        LocalDate endDate = booking.getEvent().getEndDate();
        if (endDate != null && endDate.isBefore(now.toLocalDate())) {
            return;
        }
        if (booking.getInvoiceRemindedAt() == null) {
            if (now.isAfter(booking.invoiceDueAt())) {
                if (warn(booking, now)) {
                    booking.setInvoiceRemindedAt(now);
                }
                bookingRepository.save(booking);
            }
        } else if (now.isAfter(booking.invoiceAutoIssueAt())) {
            invoiceService.issueOverdue(booking, now);
        }
    }

    /**
     * ส่งไม่ได้จะลองใหม่รอบหน้าโดยยังไม่เริ่มนับวันผ่อนผัน
     *
     * @return true เมื่อเริ่มนับวันผ่อนผันได้
     */
    private boolean warn(Booking booking, LocalDateTime now) {
        try {
            mailer.send(InvoiceNotice.overdue(booking));
            return true;
        } catch (RuntimeException failure) {
            if (booking.getInvoiceWarningFailedAt() == null) {
                booking.setInvoiceWarningFailedAt(now);
            }
            // อีเมลที่ส่งไม่ได้ถาวรต้องไม่ทำให้ใบแจ้งหนี้ค้างอยู่ตลอดไป
            boolean giveUp = now.isAfter(
                    BusinessDay.add(booking.getInvoiceWarningFailedAt(), WARNING_RETRY_BUSINESS_DAY));
            if (giveUp) {
                log.error("Overdue warning for booking {} could not be sent, grace period starts without it",
                        booking.getId(), failure);
            } else {
                log.warn("Overdue warning for booking {} failed, will retry", booking.getId(), failure);
            }
            return giveUp;
        }
    }
}
