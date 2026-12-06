package com.event.backend.modules.admin.service;

import com.event.backend.common.mail.MailService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * ส่งอีเมลแจ้งผลหลัง commit เท่านั้น เพื่อไม่ส่งอีเมลของงานที่ rollback
 * ถ้าส่งไม่สำเร็จ แค่บันทึก log ผลพิจารณายังคงอยู่ (ไม่มีคิวส่งซ้ำ)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrganizerDecisionMailer {

    private final MailService mailService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDecided(OrganizerDecidedEvent event) {
        try {
            if (event.approved()) {
                mailService.send(event.contactEmail(), approvedSubject(event), approvedText(event));
            } else {
                mailService.send(event.contactEmail(), rejectedSubject(event), rejectedText(event));
            }
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลแจ้งผลคำขอ {} ไม่สำเร็จ: {}", event.requestCode(), ex.getMessage());
        }
    }

    static String approvedSubject(OrganizerDecidedEvent event) {
        return "คำขอสมัครผู้จัดงาน " + event.requestCode() + " ได้รับการอนุมัติ";
    }

    static String approvedText(OrganizerDecidedEvent event) {
        return "เรียนคุณ%s%n%nคำขอสมัครผู้จัดงานของ %s (เลขที่ %s) ได้รับการอนุมัติแล้ว"
                .formatted(event.contactName(), event.businessName(), event.requestCode());
    }

    static String rejectedSubject(OrganizerDecidedEvent event) {
        return "คำขอสมัครผู้จัดงาน " + event.requestCode() + " ไม่ได้รับการอนุมัติ";
    }

    static String rejectedText(OrganizerDecidedEvent event) {
        return ("เรียนคุณ%s%n%nคำขอสมัครผู้จัดงานของ %s (เลขที่ %s) ไม่ได้รับการอนุมัติ%n%n"
                + "หัวข้อ: %s%nรายละเอียด: %s%n%nคุณแก้ไขตามเหตุผลข้างต้นแล้วสมัครใหม่ได้")
                .formatted(event.contactName(), event.businessName(), event.requestCode(),
                        event.rejectTopic(), event.rejectDetail());
    }
}
