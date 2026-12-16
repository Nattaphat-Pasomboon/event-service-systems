package com.event.backend.common.mail;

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
public class MailAlertMailer {

    private final MailService mailService;
    private final MailTemplateRenderer renderer;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAlert(MailAlert alert) {
        try {
            send(alert);
        } catch (RuntimeException failure) {
            log.warn("Sending alert '{}' failed", alert.title(), failure);
        }
    }

    void send(MailAlert alert) {
        String html = renderer.render("mail/booking-notice", Map.of("title", alert.title(),
                "recipientName", alert.recipientName() == null ? "" : alert.recipientName(),
                "message", alert.message(), "reason", ""));
        mailService.sendHtml(alert.recipientEmail(), alert.title(), html, alert.message());
    }
}
