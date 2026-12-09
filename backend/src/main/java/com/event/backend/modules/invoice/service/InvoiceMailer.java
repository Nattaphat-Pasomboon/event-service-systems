package com.event.backend.modules.invoice.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.format.DateTimeFormatter;
import java.util.Map;

/** ใบแจ้งหนี้ส่งหลัง commit เท่านั้น ส่งไม่สำเร็จแค่บันทึก log ใบแจ้งหนี้ยังอยู่ ส่วนคำเตือนส่งตรงเพื่อให้ job รู้ผล */
@Slf4j
@Component
@RequiredArgsConstructor
public class InvoiceMailer {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MailService mailService;
    private final MailTemplateRenderer templateRenderer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotice(InvoiceNotice notice) {
        try {
            send(notice);
        } catch (RuntimeException ex) {
            log.warn("ส่งอีเมลใบแจ้งหนี้ของ Event {} ไม่สำเร็จ: {}", notice.eventCode(), ex.getMessage());
        }
    }

    /** โยน error เมื่อส่งไม่สำเร็จ สำหรับผู้เรียกที่ต้องรู้ผลก่อนทำขั้นต่อไป */
    void send(InvoiceNotice notice) {
        if (notice.recipientEmail() == null) {
            log.warn("ใบแจ้งหนี้ของ Event {} ไม่มีอีเมลผู้รับ ข้ามการแจ้ง {}", notice.eventCode(), notice.type());
            return;
        }
        String html = templateRenderer.render("mail/booking-notice", Map.of(
                "title", title(notice.type()),
                "recipientName", nullToEmpty(notice.recipientName()),
                "message", message(notice),
                "reason", ""));
        mailService.sendHtml(notice.recipientEmail(), title(notice.type()) + " " + notice.eventCode(),
                html, text(notice));
    }

    static String title(InvoiceNotice.Type type) {
        return switch (type) {
            case ISSUED -> "ใบแจ้งหนี้ค่าเช่าบูธ";
            case OVERDUE -> "มีการจองที่ยังไม่ได้ออกใบแจ้งหนี้";
        };
    }

    static String message(InvoiceNotice notice) {
        String where = "โซน %s ของงาน %s (%s)".formatted(
                notice.zoneName(), nullToEmpty(notice.eventName()), notice.eventCode());
        return switch (notice.type()) {
            case ISSUED -> "ใบแจ้งหนี้ %s ของการจองบูธ %s ยอดชำระ %s บาท กรุณาชำระภายในวันที่ %s"
                    .formatted(notice.invoiceNumber(), where, notice.total().toPlainString(),
                            notice.dueDate().format(DATE));
            case OVERDUE -> "การจองของคุณ%s (%s บูธ %s) เลยกำหนดออกใบแจ้งหนี้แล้ว ถ้ายังไม่ออกภายใน 1 วันทำการ ระบบจะออกให้อัตโนมัติ"
                    .formatted(nullToEmpty(notice.vendorName()), where, nullToEmpty(notice.boothCode()));
        };
    }

    static String text(InvoiceNotice notice) {
        return "เรียนคุณ%s%n%n%s".formatted(nullToEmpty(notice.recipientName()), message(notice));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
