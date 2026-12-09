package com.event.backend.modules.penalty.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;

import java.time.LocalDateTime;
import java.util.Map;

import static com.event.backend.modules.booking.BookingFixture.account;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PenaltyMailerTest {

    private static final LocalDateTime UNTIL = LocalDateTime.of(2027, 6, 14, 10, 0);

    private final MailService mailService = mock(MailService.class);
    private final MailTemplateRenderer renderer = mock(MailTemplateRenderer.class);
    private final PenaltyMailer mailer = new PenaltyMailer(mailService, renderer);
    private final UserAccount vendor = account("vendor@example.com", "ผู้ค้า");

    @Test
    void everyTypeHasATitleAndAMessage() {
        for (PenaltyNotice.Type type : PenaltyNotice.Type.values()) {
            PenaltyNotice notice = PenaltyNotice.of(type, vendor, 2, UNTIL, "");
            assertThat(PenaltyMailer.title(type)).isNotBlank();
            assertThat(PenaltyMailer.message(notice)).isNotBlank();
        }
    }

    @Test
    void messagesTellTheVendorWhatHappens() {
        assertThat(PenaltyMailer.message(PenaltyNotice.of(PenaltyNotice.Type.WARNING, vendor, 1, null, "")))
                .contains("ครั้งที่ 1", "2 ครั้ง");
        assertThat(PenaltyMailer.message(PenaltyNotice.of(PenaltyNotice.Type.APPEAL_REQUIRED, vendor, 2, null, "")))
                .contains("ครบ 2 ครั้ง", "อุทธรณ์");
        assertThat(PenaltyMailer.message(PenaltyNotice.of(PenaltyNotice.Type.BANNED, vendor, 3, UNTIL, "")))
                .contains("ครบ 3 ครั้ง", "14/06/2027");
        assertThat(PenaltyMailer.message(PenaltyNotice.of(PenaltyNotice.Type.BAN_LIFTED, vendor, 0, null, "")))
                .contains("จองงานได้อีกครั้ง");
    }

    @Test
    void reasonIsShownOnlyWhenThereIsOne() {
        PenaltyNotice rejected = PenaltyNotice.of(PenaltyNotice.Type.APPEAL_REJECTED, vendor, 2, null, "หลักฐานไม่พอ");
        PenaltyNotice warning = PenaltyNotice.of(PenaltyNotice.Type.WARNING, vendor, 1, null, null);

        assertThat(PenaltyMailer.text(rejected)).startsWith("เรียนคุณผู้ค้า").contains("เหตุผล: หลักฐานไม่พอ");
        assertThat(PenaltyMailer.text(warning)).doesNotContain("เหตุผล");
        assertThat(warning.reason()).isEmpty();
    }

    @SuppressWarnings("unchecked")
    @Test
    void sendsHtmlAndTextToTheVendorWithReasonInModel() {
        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        when(renderer.render(anyString(), anyMap())).thenReturn("<html/>");

        mailer.send(PenaltyNotice.of(PenaltyNotice.Type.APPEAL_ACCEPTED, vendor, 2, null, "อนุมัติ"));

        verify(renderer).render(eq("mail/booking-notice"), model.capture());
        assertThat(model.getValue()).containsEntry("reason", "อนุมัติ").containsEntry("recipientName", "ผู้ค้า");
        verify(mailService).sendHtml(eq("vendor@example.com"), eq("อุทธรณ์ได้รับการอนุมัติ"), eq("<html/>"),
                anyString());
    }

    @Test
    void skipsWhenVendorHasNoEmail() {
        vendor.setEmail(null);

        mailer.onNotice(PenaltyNotice.of(PenaltyNotice.Type.WARNING, vendor, 1, null, null));

        verifyNoInteractions(mailService);
    }

    @Test
    void sendThrowsButAfterCommitFailureIsOnlyLogged() {
        when(renderer.render(anyString(), anyMap())).thenReturn("<html/>");
        doThrow(new MailSendException("smtp down")).when(mailService)
                .sendHtml(anyString(), anyString(), anyString(), anyString());
        PenaltyNotice notice = PenaltyNotice.of(PenaltyNotice.Type.WARNING, vendor, 1, null, null);

        assertThatThrownBy(() -> mailer.send(notice)).isInstanceOf(MailSendException.class);
        assertThatCode(() -> mailer.onNotice(notice)).doesNotThrowAnyException();
    }
}
