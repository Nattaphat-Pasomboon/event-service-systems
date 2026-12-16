package com.event.backend.modules.payment.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.format.DateTimeFormatter;
import java.util.Map;

/** อีเมลเรื่องการชำระเงินส่งหลัง commit เท่านั้น ส่งไม่สำเร็จแค่บันทึก log การชำระเงินยังมีผลตามเดิม */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentMailer {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotice(PaymentNotice notice) {
        try {
            send(notice);
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลการชำระเงินของ Event {} ไม่สำเร็จ: {}", notice.eventCode(), ex.getMessage());
        }
    }

    void send(PaymentNotice notice) {
        if (notice.recipientEmail() == null) {
            log.warn("การชำระเงินของ Event {} ไม่มีอีเมลผู้รับ ข้ามการแจ้ง {}", notice.eventCode(), notice.type());
            return;
        }
        String html = templateRenderer.render("mail/booking-notice", Map.of(
                "title", title(notice.type()),
                "recipientName", nullToEmpty(notice.recipientName()),
                "message", message(notice),
                "reason", notice.type() == PaymentNotice.Type.REJECTED ? notice.reason() : ""));
        mailService.sendHtml(notice.recipientEmail(), title(notice.type()) + " " + notice.eventCode(),
                html, text(notice));
    }

    static String title(PaymentNotice.Type type) {
        return switch (type) {
            case SLIP_SUBMITTED -> "มีสลิปรอตรวจสอบ";
            case CONFIRMED -> "ยืนยันการชำระเงินแล้ว";
            case REJECTED -> "สลิปไม่ผ่านการตรวจสอบ";
            case CANCELLED -> "การจองถูกยกเลิก";
            case EXPIRED -> "การจองหมดอายุ";
        };
    }

    static String message(PaymentNotice notice) {
        String where = "โซน %s ของงาน %s (%s) บูธ %s".formatted(
                notice.zoneName(), nullToEmpty(notice.eventName()), notice.eventCode(),
                nullToEmpty(notice.boothCode()));
        return switch (notice.type()) {
            case SLIP_SUBMITTED -> "ผู้ค้า%s ส่งสลิปชำระเงินครั้งที่ %d ยอด %s บาท ของการจอง%s รอคุณตรวจสอบ"
                    .formatted(nullToEmpty(notice.vendorName()), notice.attemptNo(),
                            notice.amount().toPlainString(), where);
            case CONFIRMED -> "ผู้จัดงานยืนยันการชำระเงินของการจอง%s แล้ว การจองของคุณเสร็จสมบูรณ์%s".formatted(where,
                    notice.checkinToken().isEmpty() ? ""
                            : " รหัสเช็คอินวันงาน (นำไปสร้าง QR ให้ทีมงานสแกน เก็บเป็นความลับ): " + notice.checkinToken()
                            + " ถ้าหารหัสนี้ไม่เจอ ขอรหัสใหม่ได้ที่หน้าการจองบนเว็บ รหัสเดิมจะใช้ไม่ได้")
                    + (notice.remaining() == null ? ""
                    : " คุณโอนเกินมา %s บาท ผู้จัดงานจะคืนส่วนเกินภายใน %s".formatted(
                    notice.remaining().toPlainString(), notice.payDueAt().format(DATE_TIME)));
            case REJECTED -> ("สลิปชำระเงินครั้งที่ %d ของการจอง%s ไม่ผ่านการตรวจสอบ ยอดที่ยังต้องชำระ %s บาท "
                    + "กรุณาส่งสลิปใหม่ภายใน %s")
                    .formatted(notice.attemptNo(), where, notice.remaining().toPlainString(),
                            notice.payDueAt().format(DATE_TIME));
            case CANCELLED -> "การจอง%s ถูกยกเลิก%s"
                    .formatted(where, notice.reason().isEmpty() ? "" : " " + notice.reason());
            case EXPIRED -> "การจอง%s หมดอายุ เพราะเลยกำหนดชำระเงินโดยไม่มีสลิปรอตรวจ บูธถูกปล่อยว่างแล้ว%s"
                    .formatted(where, notice.amount() == null ? ""
                            : " ผู้จัดงานจะคืนเงิน %s บาท ภายใน %s".formatted(notice.amount().toPlainString(),
                            notice.payDueAt().format(DATE_TIME)));
        };
    }

    static String text(PaymentNotice notice) {
        return "เรียนคุณ%s%n%n%s%s".formatted(nullToEmpty(notice.recipientName()), message(notice),
                notice.type() == PaymentNotice.Type.REJECTED ? "\nเหตุผล: " + notice.reason() : "");
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
