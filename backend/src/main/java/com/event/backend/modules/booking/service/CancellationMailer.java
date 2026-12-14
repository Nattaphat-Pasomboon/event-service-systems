package com.event.backend.modules.booking.service;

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
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class CancellationMailer {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotice(CancellationNotice notice) {
        try {
            send(notice);
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลการยกเลิกการจองของ Event {} ไม่สำเร็จ: {}", notice.eventCode(), ex.getMessage());
        }
    }

    void send(CancellationNotice notice) {
        if (notice.recipientEmail() == null) {
            log.warn("Event {} ไม่มีอีเมลผู้รับ ข้ามการแจ้ง {}", notice.eventCode(), notice.type());
            return;
        }
        String title = title(notice.type());
        String html = templateRenderer.render("mail/booking-notice", Map.of(
                "title", title,
                "recipientName", Objects.toString(notice.recipientName(), ""),
                "message", message(notice),
                "reason", notice.reason()));
        mailService.sendHtml(notice.recipientEmail(), title + " " + notice.eventCode(), html,
                "เรียนคุณ%s%n%n%s%nเหตุผล: %s".formatted(Objects.toString(notice.recipientName(), ""),
                        message(notice), notice.reason()));
    }

    static String title(CancellationNotice.Type type) {
        return switch (type) {
            case VENDOR_CONFIRMED -> "ยกเลิกการจองแล้ว";
            case ORGANIZER_NOTIFIED -> "ผู้ค้ายกเลิกการจอง";
        };
    }

    static String message(CancellationNotice notice) {
        String where = "โซน %s ของงาน %s (%s)%s".formatted(notice.zoneName(), Objects.toString(notice.eventName(), ""),
                notice.eventCode(), notice.boothCode() == null ? "" : " บูธ " + notice.boothCode());
        boolean refund = notice.refundAmount() != null;
        return switch (notice.type()) {
            case VENDOR_CONFIRMED -> "ยกเลิกการจอง%s เรียบร้อยแล้ว บูธว่างให้ผู้ค้ารายอื่นจอง%s".formatted(where,
                    refund ? " คุณจะได้รับเงินคืน %s บาท ภายในวันที่ %s".formatted(
                            notice.refundAmount().toPlainString(), notice.refundDueAt().format(DATE))
                            : " ไม่มีเงินต้องคืนตามเงื่อนไขของงาน");
            case ORGANIZER_NOTIFIED -> "ผู้ค้า%s ยกเลิกการจอง%s บูธว่างแล้ว%s".formatted(
                    Objects.toString(notice.vendorName(), ""), where,
                    refund ? " ต้องคืนเงิน %s บาท ภายในวันที่ %s แล้วบันทึกในหน้ารายการคืนเงิน".formatted(
                            notice.refundAmount().toPlainString(), notice.refundDueAt().format(DATE))
                            : " ไม่มีเงินต้องคืน");
        };
    }
}
