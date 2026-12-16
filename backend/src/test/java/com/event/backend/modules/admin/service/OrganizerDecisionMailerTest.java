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
import static org.mockito.Mockito.when;

class OrganizerDecisionMailerTest {

    private final MailService mailService = mock(MailService.class);
    private final MailTemplateRenderer templateRenderer = mock(MailTemplateRenderer.class);
    private final OrganizerDecisionMailer mailer = new OrganizerDecisionMailer(mailService, templateRenderer);

    private final java.util.UUID userId = java.util.UUID.randomUUID();

    @Test
    void approvedMailUsesApprovedTemplateAndGoesToContactEmail() {
        when(templateRenderer.render(eq("mail/organizer-approved"), any())).thenReturn("<html>approved</html>");

        mailer.onDecided(new OrganizerDecidedEvent("ORG-0012", "สมชาย", "a@example.com", "ร้านตัวอย่าง",
                true, null, null, userId));

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendHtml(eq("a@example.com"), subject.capture(), eq("<html>approved</html>"),
                anyString(), eq(userId));
        assertThat(subject.getValue()).contains("ORG-0012").contains("ได้รับการอนุมัติ");
    }

    @Test
    void rejectedMailPassesTopicAndDetailToTemplateAndPlainText() {
        when(templateRenderer.render(eq("mail/organizer-rejected"), any())).thenReturn("<html>rejected</html>");

        mailer.onDecided(new OrganizerDecidedEvent("ORG-0012", "สมชาย", "a@example.com", "ร้านตัวอย่าง",
                false, "เอกสารไม่ครบ", "ขาดสำเนาบัตร", userId));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> variables = ArgumentCaptor.forClass(Map.class);
        verify(templateRenderer).render(eq("mail/organizer-rejected"), variables.capture());
        assertThat(variables.getValue()).containsEntry("rejectTopic", "เอกสารไม่ครบ")
                .containsEntry("rejectDetail", "ขาดสำเนาบัตร").containsEntry("requestCode", "ORG-0012");
        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> plain = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendHtml(eq("a@example.com"), subject.capture(), eq("<html>rejected</html>"),
                plain.capture(), eq(userId));
        assertThat(subject.getValue()).contains("ไม่ได้รับการอนุมัติ");
        assertThat(plain.getValue()).contains("เอกสารไม่ครบ").contains("ขาดสำเนาบัตร").contains("สมัครใหม่ได้");
    }

    @Test
    void sendFailureDoesNotPropagate() {
        when(templateRenderer.render(anyString(), any())).thenReturn("<html/>");
        doThrow(new MailSendException("down")).when(mailService)
                .sendHtml(anyString(), anyString(), anyString(), anyString(), any());

        assertThatCode(() -> mailer.onDecided(new OrganizerDecidedEvent("ORG-0012", "สมชาย", "a@example.com",
                "ร้านตัวอย่าง", true, null, null, userId))).doesNotThrowAnyException();
    }

    @Test
    void templateFailureDoesNotPropagate() {
        when(templateRenderer.render(anyString(), any())).thenThrow(new IllegalStateException("bad template"));

        assertThatCode(() -> mailer.onDecided(new OrganizerDecidedEvent("ORG-0012", "สมชาย", "a@example.com",
                "ร้านตัวอย่าง", true, null, null, userId))).doesNotThrowAnyException();
    }
}
