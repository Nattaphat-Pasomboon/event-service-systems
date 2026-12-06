package com.event.backend.common.mail;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class MailServiceTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final MailService mailService = new MailService(mailSender, "no-reply@example.com");

    @Test
    void sendBuildsPlainTextMessageFromConfiguredSender() {
        mailService.send("a@example.com", "หัวข้อ", "เนื้อหา");

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(sent.capture());
        assertThat(sent.getValue().getFrom()).isEqualTo("no-reply@example.com");
        assertThat(sent.getValue().getTo()).containsExactly("a@example.com");
        assertThat(sent.getValue().getSubject()).isEqualTo("หัวข้อ");
        assertThat(sent.getValue().getText()).isEqualTo("เนื้อหา");
    }

    @Test
    void sendPropagatesSmtpFailureToCaller() {
        doThrow(new MailSendException("down")).when(mailSender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> mailService.send("a@example.com", "s", "t"))
                .isInstanceOf(MailSendException.class);
    }
}
