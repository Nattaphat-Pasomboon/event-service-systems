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
 * ส่งอีเมลแจ้งผู้จัดงานหลัง commit เท่านั้น เพื่อไม่ส่งอีเมลของงานที่ rollback
 * ถ้าส่งไม่สำเร็จ แค่บันทึก log ผลตรวจยังคงอยู่ (ไม่มีคิวส่งซ้ำ)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventDecisionMailer {

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDecided(EventDecidedEvent event) {
        try {
            if (event.organizerEmail() == null) {
                log.warn("Event {} ไม่มีอีเมลผู้จัดงาน ข้ามการแจ้งผลตรวจ", event.eventCode());
                return;
            }
            String template = event.approved() ? "mail/event-approved" : "mail/event-returned";
            mailService.sendHtml(event.organizerEmail(), subject(event),
                    templateRenderer.render(template, variables(event)), text(event));
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลแจ้งผลตรวจ Event {} ไม่สำเร็จ: {}", event.eventCode(), ex.getMessage());
        }
    }

    private static Map<String, Object> variables(EventDecidedEvent event) {
        return Map.of("organizerName", nullToEmpty(event.organizerName()),
                "eventName", nullToEmpty(event.eventName()), "eventCode", event.eventCode(),
                "fixSection", nullToEmpty(event.fixSection()), "reason", nullToEmpty(event.reason()));
    }

    static String subject(EventDecidedEvent event) {
        return event.approved()
                ? "Event " + event.eventCode() + " ได้รับการอนุมัติและเปิดรับจองแล้ว"
                : "Event " + event.eventCode() + " ถูกส่งกลับให้แก้ไข";
    }

    static String text(EventDecidedEvent event) {
        if (event.approved()) {
            return "เรียนคุณ%s%n%nEvent %s (%s) ได้รับการอนุมัติ และเปิดรับจองแล้ว"
                    .formatted(nullToEmpty(event.organizerName()), nullToEmpty(event.eventName()), event.eventCode());
        }
        return ("เรียนคุณ%s%n%nEvent %s (%s) ถูกส่งกลับเป็น Draft%n%n"
                + "จุดที่ต้องแก้: %s%nเหตุผล: %s%n%nแก้ไขแล้วส่งตรวจใหม่ได้")
                .formatted(nullToEmpty(event.organizerName()), nullToEmpty(event.eventName()), event.eventCode(),
                        event.fixSection(), event.reason());
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
