package com.event.backend.modules.payment.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.common.mail.MailAlert;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * สลิปที่รอผู้จัดงานตรวจเกิน 1 วันทำการ เตือนผู้จัดงาน แล้วเลยไปอีก 1 วันทำการยังไม่ตรวจ แจ้ง Admin (REQ.md T6.1, T6.2)
 * อย่างละครั้งต่อสลิป เวลาที่แจ้งเก็บที่สลิป รันซ้ำไม่แจ้งซ้ำ
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SlipReviewReminderJob {

    static final int REVIEW_BUSINESS_DAY = 1;
    static final int ADMIN_BUSINESS_DAY = 1;

    private final PaymentRepository paymentRepository;
    private final UserAccountRepository userAccountRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionOperations transaction;

    @Scheduled(cron = "${app.slip-review-reminder.cron}", zone = "Asia/Bangkok")
    public void run() {
        process(LocalDateTime.now(BackendApplication.TIME_ZONE));
    }

    void process(LocalDateTime now) {
        // วันทำการไม่สั้นกว่าวันปฏิทิน สลิปที่ใหม่กว่านี้จึงยังไม่ถึงกำหนดแน่นอน
        List<UUID> candidate = paymentRepository.findIdAwaitingReviewAlert(Payment.Status.PENDING,
                now.minusDays(REVIEW_BUSINESS_DAY), PaymentRules.PAYABLE);
        for (UUID id : candidate) {
            try {
                // แยก transaction ต่อสลิป รายการที่พังไม่ลากรายการอื่น rollback ไปด้วย
                transaction.executeWithoutResult(status -> processOne(id, now));
            } catch (RuntimeException failure) {
                log.warn("Review reminder of slip {} failed", id, failure);
            }
        }
    }

    private void processOne(UUID id, LocalDateTime now) {
        Payment payment = paymentRepository.findByIdForUpdate(id).orElse(null);
        // ผู้จัดงานอาจตรวจไปแล้วระหว่างที่รอล็อก และงานที่จบหรือยกเลิกแล้วไม่มีอะไรให้ตรวจ
        if (payment == null || payment.getStatus() != Payment.Status.PENDING
                || !PaymentRules.PAYABLE.contains(payment.getInvoice().getBooking().getEvent().getStatus())) {
            return;
        }
        if (payment.getReviewerRemindedAt() == null) {
            if (now.isAfter(BusinessDay.add(payment.getSubmittedAt(), REVIEW_BUSINESS_DAY))) {
                remindOrganizer(payment);
                payment.setReviewerRemindedAt(now);
                paymentRepository.save(payment);
            }
        } else if (payment.getAdminNotifiedAt() == null
                && now.isAfter(BusinessDay.add(payment.getReviewerRemindedAt(), ADMIN_BUSINESS_DAY))) {
            notifyAdmin(payment);
            payment.setAdminNotifiedAt(now);
            paymentRepository.save(payment);
        }
    }

    private void remindOrganizer(Payment payment) {
        Event event = payment.getInvoice().getBooking().getEvent();
        UserAccount organizer = event.getOrganizer();
        eventPublisher.publishEvent(new MailAlert(organizer.getEmail(), organizer.getDisplayName(),
                "มีสลิปรอตรวจเกินกำหนด",
                ("สลิปชำระเงินของผู้ค้า%s งาน %s ส่งมาตั้งแต่ %s ยังรอคุณตรวจสอบ กรุณาตรวจในระบบ "
                        + "ถ้ายังไม่ตรวจภายใน 1 วันทำการ ระบบจะแจ้ง Admin").formatted(
                        payment.getInvoice().getBooking().getVendor().getDisplayName(), event.getName(),
                        payment.getSubmittedAt().toLocalDate())));
    }

    private void notifyAdmin(Payment payment) {
        Event event = payment.getInvoice().getBooking().getEvent();
        String message = ("ผู้จัดงาน %s (%s) ยังไม่ตรวจสลิปของงาน %s ที่ส่งมาตั้งแต่ %s แม้เตือนไปแล้ว "
                + "กรุณาติดตามผู้จัดงาน").formatted(event.getOrganizer().getDisplayName(),
                event.getOrganizer().getEmail(), event.getName(), payment.getSubmittedAt().toLocalDate());
        for (UserAccount admin : userAccountRepository.findByRole(UserAccount.Role.ADMIN)) {
            eventPublisher.publishEvent(new MailAlert(admin.getEmail(), admin.getDisplayName(),
                    "ผู้จัดงานไม่ตรวจสลิปเกินกำหนด", message));
        }
    }
}
