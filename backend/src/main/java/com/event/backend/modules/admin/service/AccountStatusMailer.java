package com.event.backend.modules.admin.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import com.event.backend.modules.admin.entity.AccountSuspension;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/**
 * ส่งอีเมลแจ้งเจ้าของบัญชีหลัง commit เท่านั้น เพื่อไม่ส่งอีเมลของงานที่ rollback
 * ถ้าส่งไม่สำเร็จ แค่บันทึก log สถานะบัญชียังคงอยู่ (ไม่มีคิวส่งซ้ำ)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccountStatusMailer {

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onChanged(AccountStatusChangedEvent event) {
        try {
            String template = event.suspended() ? "mail/account-suspended" : "mail/account-reactivated";
            Map<String, Object> variables = Map.of("displayName", event.displayName(),
                    "typeLabel", event.suspended() ? typeLabel(event.type()) : "",
                    "reason", event.suspended() ? event.reason() : "");
            mailService.sendHtml(event.email(), subject(event),
                    templateRenderer.render(template, variables), text(event));
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลแจ้งสถานะบัญชีไม่สำเร็จ: {}", ex.getMessage());
        }
    }

    static String subject(AccountStatusChangedEvent event) {
        return event.suspended() ? "บัญชีของคุณถูกระงับ" : "บัญชีของคุณเปิดใช้งานแล้ว";
    }

    static String text(AccountStatusChangedEvent event) {
        if (!event.suspended()) {
            return "เรียนคุณ%s%n%nบัญชีของคุณเปิดใช้งานอีกครั้งแล้ว".formatted(event.displayName());
        }
        return ("เรียนคุณ%s%n%nบัญชีของคุณถูกระงับ%s%nเหตุผล: %s%n%n"
                + "เข้าสู่ระบบเพื่อดูรายละเอียดได้ แต่จะใช้งานไม่ได้จนกว่าจะเปิดใช้งาน")
                .formatted(event.displayName(), typeLabel(event.type()), event.reason());
    }

    private static String typeLabel(AccountSuspension.Type type) {
        return type == AccountSuspension.Type.PERMANENT ? "ถาวร" : "ชั่วคราว";
    }
}
