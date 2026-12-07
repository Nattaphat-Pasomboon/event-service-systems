package com.event.backend.modules.admin.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EventDecisionMailerTest {

    private final MailService mailService = mock(MailService.class);
    private final MailTemplateRenderer templateRenderer = mock(MailTemplateRenderer.class);
    private final EventDecisionMailer mailer = new EventDecisionMailer(mailService, templateRenderer);

    @Test
    void approvedMailUsesApprovedTemplateAndGoesToOrganizer() {
        when(templateRenderer.render(eq("mail/event-approved"), any())).thenReturn("<html>ok</html>");

        mailer.onDecided(new EventDecidedEvent("EV-0021", "ตลาดนัด", "สมชาย", "o@example.com", true, null, null));

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendHtml(eq("o@example.com"), subject.capture(), eq("<html>ok</html>"), anyString());
        assertThat(subject.getValue()).contains("EV-0021").contains("อนุมัติ");
    }

    @Test
    void returnedMailCarriesFixSectionAndReason() {
        when(templateRenderer.render(eq("mail/event-returned"), any())).thenReturn("<html>back</html>");

        mailer.onDecided(new EventDecidedEvent("EV-0021", "ตลาดนัด", "สมชาย", "o@example.com", false,
                "ผังบูธ", "ผังยังไม่ครบ"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> variables = ArgumentCaptor.forClass(Map.class);
        verify(templateRenderer).render(eq("mail/event-returned"), variables.capture());
        assertThat(variables.getValue()).containsEntry("fixSection", "ผังบูธ").containsEntry("reason", "ผังยังไม่ครบ");
        ArgumentCaptor<String> plain = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendHtml(eq("o@example.com"), anyString(), eq("<html>back</html>"), plain.capture());
        assertThat(plain.getValue()).contains("ผังบูธ").contains("ผังยังไม่ครบ").contains("ส่งตรวจใหม่");
    }

    @Test
    void skipsWhenOrganizerHasNoEmail() {
        mailer.onDecided(new EventDecidedEvent("EV-0021", "ตลาดนัด", null, null, true, null, null));

        verifyNoInteractions(mailService);
    }

    @Test
    void mailFailureDoesNotPropagate() {
        when(templateRenderer.render(anyString(), any())).thenReturn("<html/>");
        doThrow(new MailSendException("smtp down")).when(mailService).sendHtml(anyString(), anyString(),
                anyString(), anyString());

        assertThatCode(() -> mailer.onDecided(new EventDecidedEvent("EV-0021", "ตลาดนัด", "สมชาย",
                "o@example.com", true, null, null))).doesNotThrowAnyException();
    }
}
