package com.event.backend.modules.invoice.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentChannelMailer {

    private static final String TITLE = "ช่องทางรับเงินของคุณถูกเปลี่ยน";
    private static final String WARNING = "ถ้าคุณไม่ได้เป็นผู้เปลี่ยน กรุณาเปลี่ยนรหัสผ่านและติดต่อผู้ดูแลระบบทันที";

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotice(PaymentChannelNotice notice) {
        try {
            String message = notice.change() + " " + WARNING;
            String html = templateRenderer.render("mail/booking-notice", Map.of(
                    "title", TITLE,
                    "recipientName", Objects.toString(notice.recipientName(), ""),
                    "message", message,
                    "reason", ""));
            mailService.sendHtml(notice.recipientEmail(), TITLE, html, message);
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลแจ้งเปลี่ยนช่องทางรับเงินไม่สำเร็จ: {}", ex.getMessage());
        }
    }
}
