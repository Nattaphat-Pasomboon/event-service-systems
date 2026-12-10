package com.event.backend.modules.refund.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.format.DateTimeFormatter;
import java.util.Map;

/** อีเมลถึงผู้ค้าเรื่องยกเลิกงานและการคืนเงิน ส่งหลัง commit และไม่ทำให้งานหลักล้มเมื่อส่งไม่ได้ */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefundMailer {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    /** ส่งนอก thread ของคำขอ ยกเลิกงานที่มีผู้ค้ามากจะไม่ค้างรอ SMTP ทีละฉบับ */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotice(RefundNotice notice) {
        try {
            send(notice);
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลยกเลิกงานหรือคืนเงินของ Event {} ไม่สำเร็จ: {}", notice.eventCode(), ex.getMessage());
        }
    }

    void send(RefundNotice notice) {
        if (notice.recipientEmail() == null) {
            log.warn("Event {} ผู้ค้าไม่มีอีเมล ข้ามการแจ้ง {}", notice.eventCode(), notice.type());
            return;
        }
        String html = templateRenderer.render("mail/booking-notice", Map.of(
                "title", title(notice.type()),
                "recipientName", nullToEmpty(notice.recipientName()),
                "message", message(notice),
                "reason", notice.reason()));
        mailService.sendHtml(notice.recipientEmail(), title(notice.type()) + " " + notice.eventCode(), html,
                text(notice));
    }

    static String title(RefundNotice.Type type) {
        return switch (type) {
            case EVENT_CANCELLED -> "งานถูกยกเลิก";
            case REFUNDED -> "ผู้จัดงานคืนเงินแล้ว";
        };
    }

    static String message(RefundNotice notice) {
        String where = "โซน %s ของงาน %s (%s)%s".formatted(notice.zoneName(), nullToEmpty(notice.eventName()),
                notice.eventCode(), notice.boothCode() == null ? "" : " บูธ " + notice.boothCode());
        return switch (notice.type()) {
            case EVENT_CANCELLED -> "งานถูกยกเลิกโดยผู้จัดงาน การจอง%s ถูกยกเลิกแล้ว%s".formatted(where,
                    notice.refundAmount() == null ? " ไม่ต้องชำระเงิน หากโอนเงินไปแล้วกรุณาติดต่อผู้จัดงาน"
                            : " คุณจะได้รับเงินคืนเต็มจำนวน %s บาท ภายในวันที่ %s%s".formatted(
                            notice.refundAmount().toPlainString(), notice.refundDueAt().format(DATE),
                            notice.unverifiedAmount().signum() == 0 ? ""
                                    : " (ในยอดนี้ %s บาท มาจากสลิปที่ยังรอผู้จัดงานตรวจสอบ)".formatted(
                                    notice.unverifiedAmount().toPlainString())));
            case REFUNDED -> "ผู้จัดงานบันทึกว่าคืนเงิน %s บาท ของการจอง%s แล้ว กรุณาตรวจสอบบัญชีของคุณ "
                    + "หากยังไม่ได้รับเงินสามารถร้องเรียนในระบบได้"
                    .formatted(notice.refundAmount().toPlainString(), where);
        };
    }

    static String text(RefundNotice notice) {
        return "เรียนคุณ%s%n%n%s%s".formatted(nullToEmpty(notice.recipientName()), message(notice),
                notice.reason().isEmpty() ? "" : "\nเหตุผล: " + notice.reason());
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
