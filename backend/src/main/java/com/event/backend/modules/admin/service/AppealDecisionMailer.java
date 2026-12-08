package com.event.backend.modules.admin.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/**
 * ส่งอีเมลแจ้งผลอุทธรณ์หลัง commit เท่านั้น เพื่อไม่ส่งอีเมลของงานที่ rollback
 * ถ้าส่งไม่สำเร็จ แค่บันทึก log ผลพิจารณายังคงอยู่ (ไม่มีคิวส่งซ้ำ)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppealDecisionMailer {

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDecided(AppealDecidedEvent event) {
        try {
            String template = event.accepted() ? "mail/appeal-accepted" : "mail/appeal-rejected";
            Map<String, Object> variableMap = Map.of("displayName", event.displayName(),
                    "appealCode", event.appealCode(), "reason", event.reason());
            mailService.sendHtml(event.email(), subject(event),
                    templateRenderer.render(template, variableMap), text(event));
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลแจ้งผลอุทธรณ์ {} ไม่สำเร็จ: {}", event.appealCode(), ex.getMessage());
        }
    }

    static String subject(AppealDecidedEvent event) {
        return "ผลการพิจารณาอุทธรณ์ " + event.appealCode();
    }

    static String text(AppealDecidedEvent event) {
        String result = event.accepted()
                ? "ได้รับการยอมรับ บัญชีของคุณใช้งานได้แล้ว"
                : "ไม่ได้รับการยอมรับ";
        return "เรียนคุณ%s%n%nคำอุทธรณ์เลขที่ %s %s%n%nข้อความจากผู้ดูแลระบบ: %s"
                .formatted(event.displayName(), event.appealCode(), result, event.reason());
    }
}
