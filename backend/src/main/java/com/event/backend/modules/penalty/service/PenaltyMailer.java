package com.event.backend.modules.penalty.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.format.DateTimeFormatter;
import java.util.Map;

/** อีเมลเรื่องบทลงโทษส่งหลัง commit เท่านั้น ส่งไม่สำเร็จแค่บันทึก log ผลของโทษยังมีตามเดิม */
@Slf4j
@Component
@RequiredArgsConstructor
public class PenaltyMailer {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotice(PenaltyNotice notice) {
        try {
            send(notice);
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลบทลงโทษ {} ไม่สำเร็จ: {}", notice.type(), ex.getMessage());
        }
    }

    void send(PenaltyNotice notice) {
        if (notice.recipientEmail() == null) {
            log.warn("ผู้ค้าไม่มีอีเมล ข้ามการแจ้ง {}", notice.type());
            return;
        }
        String html = templateRenderer.render("mail/booking-notice", Map.of(
                "title", title(notice.type()),
                "recipientName", nullToEmpty(notice.recipientName()),
                "message", message(notice),
                "reason", showsReason(notice) ? notice.reason() : ""));
        mailService.sendHtml(notice.recipientEmail(), title(notice.type()), html, text(notice));
    }

    static String title(PenaltyNotice.Type type) {
        return switch (type) {
            case WARNING -> "แจ้งเตือน: ไม่เข้าร่วมงาน";
            case APPEAL_REQUIRED -> "ต้องอุทธรณ์ขอสิทธิ์จองคืน";
            case BANNED -> "ถูกห้ามจอง 6 เดือน";
            case BAN_LIFTED -> "เปิดสิทธิ์จองอีกครั้ง";
            case APPEAL_ACCEPTED -> "อุทธรณ์ได้รับการอนุมัติ";
            case APPEAL_REJECTED -> "อุทธรณ์ไม่ได้รับการอนุมัติ";
        };
    }

    static String message(PenaltyNotice notice) {
        return switch (notice.type()) {
            case WARNING -> "คุณไม่เข้าร่วมงานที่จองไว้ (ครั้งที่ %d) หากถูกบันทึกครบ 2 ครั้ง จะจองไม่ได้จนกว่าจะอุทธรณ์ขอสิทธิ์คืน"
                    .formatted(notice.noShowCount());
            case APPEAL_REQUIRED -> ("คุณไม่เข้าร่วมงานที่จองไว้ครบ %d ครั้ง ตอนนี้จองงานใหม่ไม่ได้ "
                    + "กรุณายื่นอุทธรณ์ขอสิทธิ์จองคืน และรอผู้ดูแลระบบอนุมัติ").formatted(notice.noShowCount());
            case BANNED -> "คุณไม่เข้าร่วมงานที่จองไว้ครบ %d ครั้ง ถูกห้ามจองจนถึงวันที่ %s"
                    .formatted(notice.noShowCount(), notice.bannedUntil().format(DATE));
            case BAN_LIFTED -> "ครบกำหนดห้ามจองแล้ว คุณจองงานได้อีกครั้ง การนับไม่เข้าร่วมเริ่มใหม่";
            case APPEAL_ACCEPTED -> "ผู้ดูแลระบบอนุมัติอุทธรณ์ของคุณแล้ว คุณจองงานได้อีกครั้ง";
            case APPEAL_REJECTED -> "ผู้ดูแลระบบไม่อนุมัติอุทธรณ์ของคุณ คุณยังจองงานใหม่ไม่ได้ ยื่นอุทธรณ์ใหม่ได้";
        };
    }

    static String text(PenaltyNotice notice) {
        return "เรียนคุณ%s%n%n%s%s".formatted(nullToEmpty(notice.recipientName()), message(notice),
                showsReason(notice) ? "\nเหตุผล: " + notice.reason() : "");
    }

    private static boolean showsReason(PenaltyNotice notice) {
        return !notice.reason().isEmpty();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
