package com.event.backend.modules.admin.service;

import com.event.backend.common.mail.MailService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OrganizerDecisionMailerTest {

    private final MailService mailService = mock(MailService.class);
    private final OrganizerDecisionMailer mailer = new OrganizerDecisionMailer(mailService);

    @Test
    void approvedMailGoesToContactEmail() {
        mailer.onDecided(new OrganizerDecidedEvent("ORG-0012", "สมชาย", "a@example.com", "ร้านตัวอย่าง",
                true, null, null));

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        verify(mailService).send(org.mockito.ArgumentMatchers.eq("a@example.com"), subject.capture(), anyString());
        assertThat(subject.getValue()).contains("ORG-0012").contains("ได้รับการอนุมัติ");
    }

    @Test
    void rejectedMailCarriesTopicAndDetail() {
        mailer.onDecided(new OrganizerDecidedEvent("ORG-0012", "สมชาย", "a@example.com", "ร้านตัวอย่าง",
                false, "เอกสารไม่ครบ", "ขาดสำเนาบัตร"));

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(mailService).send(org.mockito.ArgumentMatchers.eq("a@example.com"), subject.capture(), text.capture());
        assertThat(subject.getValue()).contains("ไม่ได้รับการอนุมัติ");
        assertThat(text.getValue()).contains("เอกสารไม่ครบ").contains("ขาดสำเนาบัตร").contains("สมัครใหม่ได้");
    }

    @Test
    void sendFailureDoesNotPropagate() {
        doThrow(new MailSendException("down")).when(mailService).send(anyString(), anyString(), anyString());

        assertThatCode(() -> mailer.onDecided(new OrganizerDecidedEvent("ORG-0012", "สมชาย", "a@example.com",
                "ร้านตัวอย่าง", true, null, null))).doesNotThrowAnyException();
    }
}
