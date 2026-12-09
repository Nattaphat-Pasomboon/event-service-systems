package com.event.backend.modules.booking.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * ส่งหลัง commit เท่านั้น เพื่อไม่ส่งอีเมลของงานที่ rollback
 * ถ้าส่งไม่สำเร็จ แค่บันทึก log ผลพิจารณายังคงอยู่ (ไม่มีคิวส่งซ้ำ)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingMailer {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotice(BookingNotice notice) {
        try {
            send(notice);
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลการจองของ Event {} ไม่สำเร็จ: {}", notice.eventCode(), ex.getMessage());
        }
    }

    /** โยน error เมื่อส่งไม่สำเร็จ สำหรับผู้เรียกที่ต้องรู้ผลก่อนทำขั้นต่อไป */
    void send(BookingNotice notice) {
        if (notice.recipientEmail() == null) {
            log.warn("การจองของ Event {} ไม่มีอีเมลผู้รับ ข้ามการแจ้ง {}", notice.eventCode(), notice.type());
            return;
        }
        String html = templateRenderer.render("mail/booking-notice", Map.of(
                "title", title(notice.type()),
                "recipientName", nullToEmpty(notice.recipientName()),
                "message", message(notice),
                "reason", nullToEmpty(notice.reason())));
        mailService.sendHtml(notice.recipientEmail(), title(notice.type()) + " " + notice.eventCode(),
                html, text(notice));
    }

    static String title(BookingNotice.Type type) {
        return switch (type) {
            case APPROVED -> "การจองบูธได้รับอนุมัติ";
            case REJECTED -> "การจองบูธไม่ได้รับอนุมัติ";
            case AUTO_CANCELLED -> "การจองบูธถูกยกเลิก";
            case REVIEW_OVERDUE -> "มีคำขอจองบูธเลยกำหนดพิจารณา";
            case ALLOCATED -> "การจองบูธได้รับการจัดสรรบูธ";
        };
    }

    static String message(BookingNotice notice) {
        String where = "โซน %s ของงาน %s (%s)".formatted(
                notice.zoneName(), nullToEmpty(notice.eventName()), notice.eventCode());
        return switch (notice.type()) {
            case APPROVED -> {
                if (notice.boothCode() == null) {
                    yield "คำขอจองบูธ " + where + " ได้รับอนุมัติ รอผู้จัดงานจัดสรรบูธ จะแจ้งให้ทราบอีกครั้งเมื่อจัดสรรแล้ว";
                }
                yield notice.invoiceManual()
                        ? "คำขอจองบูธ " + where + " ได้รับอนุมัติ รอผู้จัดงานออกใบแจ้งหนี้ จะแจ้งให้ทราบอีกครั้งเมื่อออกแล้ว"
                        : "คำขอจองบูธ " + where + " ได้รับอนุมัติ สถานะเป็นรอชำระเงิน";
            }
            case REJECTED -> "คำขอจองบูธ " + where + " ไม่ได้รับอนุมัติ";
            case AUTO_CANCELLED -> "คำขอจองบูธ " + where + " ถูกยกเลิกโดยระบบ";
            case ALLOCATED -> "คำขอจองบูธ " + where + " ได้รับการจัดสรรบูธ " + nullToEmpty(notice.boothCode())
                    + (notice.invoiceManual() ? " รอผู้จัดงานออกใบแจ้งหนี้ จะแจ้งให้ทราบอีกครั้งเมื่อออกแล้ว" : "");
            case REVIEW_OVERDUE -> "คำขอจองบูธ " + where
                    + " ของคุณ" + nullToEmpty(notice.vendorName())
                    + " ที่ส่งเมื่อ " + notice.submittedDate().format(DATE)
                    + " เลยกำหนดพิจารณาแล้ว ถ้ายังไม่พิจารณาภายใน 1 วันทำการ ระบบจะยกเลิกคำขอ";
        };
    }

    static String text(BookingNotice notice) {
        String reason = notice.reason() == null ? "" : "%n%nเหตุผล: %s".formatted(notice.reason());
        return "เรียนคุณ%s%n%n%s".formatted(nullToEmpty(notice.recipientName()), message(notice)) + reason;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
