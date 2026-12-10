package com.event.backend.modules.refund.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class RefundAlertMailer {

    private final MailService mailService;
    private final MailTemplateRenderer renderer;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAlert(RefundAlert alert) {
        try {
            send(alert);
        } catch (RuntimeException failure) {
            log.warn("Sending refund alert '{}' failed", alert.title(), failure);
        }
    }

    void send(RefundAlert alert) {
        String html = renderer.render("mail/booking-notice", Map.of("title", alert.title(),
                "recipientName", alert.recipientName() == null ? "" : alert.recipientName(),
                "message", alert.message(), "reason", ""));
        mailService.sendHtml(alert.recipientEmail(), alert.title(), html, alert.message());
    }
}
