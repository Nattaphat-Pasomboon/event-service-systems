package com.event.backend.modules.invoice.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InvoiceMailerTest {

    private final MailService mailService = mock(MailService.class);
    private final MailTemplateRenderer renderer = mock(MailTemplateRenderer.class);
    private final InvoiceMailer mailer = new InvoiceMailer(mailService, renderer);

    @Test
    void issuedMessageHasNumberTotalAndDueDate() {
        assertThat(InvoiceMailer.message(issued("v@example.com")))
                .contains("INV-2026-0007", "1605.00 บาท", "15/12/2026", "โซน A", "EV-0001");
        assertThat(InvoiceMailer.text(issued("v@example.com"))).startsWith("เรียนคุณผู้รับ");
    }

    @Test
    void overdueMessageAsksOrganizerToIssueWithinOneDay() {
        assertThat(InvoiceMailer.message(overdue("o@example.com")))
                .contains("เลยกำหนดออกใบแจ้งหนี้", "1 วันทำการ", "บูธ A05", "ของคุณผู้ค้า");
    }

    @Test
    void everyTypeHasItsOwnTitle() {
        assertThat(InvoiceNotice.Type.values()).extracting(InvoiceMailer::title).doesNotHaveDuplicates();
    }

    @Test
    void sendsHtmlAndTextToRecipient() {
        when(renderer.render(anyString(), org.mockito.ArgumentMatchers.anyMap())).thenReturn("<html/>");

        mailer.send(issued("v@example.com"));

        verify(mailService).sendHtml(org.mockito.ArgumentMatchers.eq("v@example.com"), anyString(),
                org.mockito.ArgumentMatchers.eq("<html/>"), anyString());
    }

    @Test
    void skipsWhenRecipientHasNoEmail() {
        mailer.onNotice(issued(null));

        verifyNoInteractions(mailService);
    }

    @Test
    void sendFailureIsRaisedToCallerButSwallowedAfterCommit() {
        when(renderer.render(anyString(), org.mockito.ArgumentMatchers.anyMap())).thenReturn("<html/>");
        doThrow(new MailSendException("smtp down")).when(mailService)
                .sendHtml(anyString(), anyString(), anyString(), anyString());

        assertThatThrownBy(() -> mailer.send(overdue("o@example.com"))).isInstanceOf(MailSendException.class);
        assertThatCode(() -> mailer.onNotice(overdue("o@example.com"))).doesNotThrowAnyException();
    }

    private static InvoiceNotice issued(String email) {
        return new InvoiceNotice(InvoiceNotice.Type.ISSUED, email, "ผู้รับ", "ตลาดนัด", "EV-0001", "A", "A05",
                "ผู้ค้า", "INV-2026-0007", new BigDecimal("1605.00"), LocalDate.of(2026, 12, 15));
    }

    private static InvoiceNotice overdue(String email) {
        return new InvoiceNotice(InvoiceNotice.Type.OVERDUE, email, "ผู้จัดงาน", "ตลาดนัด", "EV-0001", "A", "A05",
                "ผู้ค้า", null, null, null);
    }
}
