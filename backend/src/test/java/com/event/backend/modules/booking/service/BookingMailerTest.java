package com.event.backend.modules.booking.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class BookingMailerTest {

    private final MailService mailService = mock(MailService.class);
    private final BookingMailer mailer = new BookingMailer(mailService, renderer());

    @Test
    void rejectedMailCarriesReasonInBothBody() {
        mailer.onNotice(notice(BookingNotice.Type.REJECTED, "v@example.com", "สินค้าไม่ตรงงาน"));

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> plain = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendHtml(eq("v@example.com"), eq("การจองบูธไม่ได้รับอนุมัติ EV-0001"),
                html.capture(), plain.capture());
        assertThat(html.getValue()).contains("เรียนคุณ", "ผู้ค้า", "โซน A", "ตลาดนัด", "เหตุผล:", "สินค้าไม่ตรงงาน");
        assertThat(plain.getValue()).contains("ผู้ค้า", "โซน A", "เหตุผล: สินค้าไม่ตรงงาน");
    }

    @Test
    void mailWithoutReasonHasNoReasonLine() {
        mailer.onNotice(notice(BookingNotice.Type.APPROVED, "v@example.com", null));

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> plain = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendHtml(eq("v@example.com"), anyString(), html.capture(), plain.capture());
        assertThat(html.getValue()).contains("รอชำระเงิน").doesNotContain("เหตุผล");
        assertThat(plain.getValue()).doesNotContain("เหตุผล");
    }

    @Test
    void everyTypeHasItsOwnTitleAndMessage() {
        assertThat(BookingNotice.Type.values()).extracting(BookingMailer::title).doesNotHaveDuplicates();
        assertThat(BookingMailer.message(notice(BookingNotice.Type.REVIEW_OVERDUE, "o@example.com", null)))
                .contains("1 วันทำการ", "ของคุณสมหญิง", "ที่ส่งเมื่อ 07/12/2026");
        assertThat(BookingMailer.message(notice(BookingNotice.Type.AUTO_CANCELLED, "v@example.com", null)))
                .contains("ยกเลิกโดยระบบ");
        assertThat(BookingMailer.message(notice(BookingNotice.Type.ALLOCATED, "v@example.com", null)))
                .contains("จัดสรรบูธ B05");
    }

    @Test
    void approvalWithoutBoothSaysAllocationIsPending() {
        BookingNotice withoutBooth = new BookingNotice(BookingNotice.Type.APPROVED, "v@example.com", "ผู้ค้า",
                "ตลาดนัด", "EV-0001", "A", null, "สมหญิง", LocalDate.of(2026, 12, 7), null, false);

        assertThat(BookingMailer.message(withoutBooth))
                .contains("รอผู้จัดงานจัดสรรบูธ").doesNotContain("รอชำระเงิน");
        assertThat(BookingMailer.message(notice(BookingNotice.Type.APPROVED, "v@example.com", null)))
                .contains("รอชำระเงิน").doesNotContain("จัดสรรบูธ");
    }

    @Test
    void approvalWhereOrganizerIssuesInvoiceSaysInvoiceIsPending() {
        assertThat(BookingMailer.message(manualInvoice(BookingNotice.Type.APPROVED)))
                .contains("รอผู้จัดงานออกใบแจ้งหนี้").doesNotContain("รอชำระเงิน");
        assertThat(BookingMailer.message(manualInvoice(BookingNotice.Type.ALLOCATED)))
                .contains("จัดสรรบูธ B05", "รอผู้จัดงานออกใบแจ้งหนี้");
        assertThat(BookingMailer.message(notice(BookingNotice.Type.ALLOCATED, "v@example.com", null)))
                .doesNotContain("ใบแจ้งหนี้");
    }

    @Test
    void skipsWhenRecipientHasNoEmail() {
        mailer.onNotice(notice(BookingNotice.Type.APPROVED, null, null));

        verifyNoInteractions(mailService);
    }

    @Test
    void sendReportsFailureToCaller() {
        doThrow(new MailSendException("smtp down")).when(mailService)
                .sendHtml(anyString(), anyString(), anyString(), anyString());

        assertThatThrownBy(() -> mailer.send(notice(BookingNotice.Type.REVIEW_OVERDUE, "o@example.com", null)))
                .isInstanceOf(MailSendException.class)
                .hasMessage("smtp down");
    }

    @Test
    void mailFailureDoesNotPropagate() {
        doThrow(new MailSendException("smtp down")).when(mailService)
                .sendHtml(anyString(), anyString(), anyString(), anyString());

        assertThatCode(() -> mailer.onNotice(notice(BookingNotice.Type.APPROVED, "v@example.com", null)))
                .doesNotThrowAnyException();
    }

    private static BookingNotice notice(BookingNotice.Type type, String email, String reason) {
        return new BookingNotice(type, email, "ผู้ค้า", "ตลาดนัด", "EV-0001", "A", reason, "สมหญิง",
                LocalDate.of(2026, 12, 7), "B05", false);
    }

    private static BookingNotice manualInvoice(BookingNotice.Type type) {
        return new BookingNotice(type, "v@example.com", "ผู้ค้า", "ตลาดนัด", "EV-0001", "A", null, "สมหญิง",
                LocalDate.of(2026, 12, 7), "B05", true);
    }

    private static MailTemplateRenderer renderer() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return new MailTemplateRenderer(engine);
    }
}
