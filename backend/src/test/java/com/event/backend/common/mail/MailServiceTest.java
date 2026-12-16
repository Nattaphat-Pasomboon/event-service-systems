package com.event.backend.common.mail;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MailServiceTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final MailService mailService = new MailService(mailSender, "no-reply@example.com", publisher);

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
    void sendPublishesTheMailForWebNotificationAndSurvivesAListenerFailure() {
        doThrow(new IllegalStateException("listener down")).when(publisher).publishEvent(any(MailSent.class));

        mailService.send("a@example.com", "หัวข้อ", "เนื้อหา");

        verify(publisher).publishEvent(new MailSent("a@example.com", "หัวข้อ", "เนื้อหา"));
        verify(mailSender).send(any(SimpleMailMessage.class));
    }

    @Test
    void sendPropagatesSmtpFailureToCaller() {
        doThrow(new MailSendException("down")).when(mailSender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> mailService.send("a@example.com", "s", "t"))
                .isInstanceOf(MailSendException.class);
    }

    @Test
    void sendHtmlBuildsMultipartWithHtmlAndPlainText() throws Exception {
        MimeMessage mime = new MimeMessage((Session) null);
        when(mailSender.createMimeMessage()).thenReturn(mime);

        mailService.sendHtml("a@example.com", "หัวข้อ", "<b>เนื้อหา</b>", "เนื้อหา");

        verify(mailSender).send(mime);
        assertThat(mime.getFrom()[0].toString()).isEqualTo("no-reply@example.com");
        assertThat(mime.getAllRecipients()[0].toString()).isEqualTo("a@example.com");
        assertThat(mime.getSubject()).isEqualTo("หัวข้อ");
        mime.saveChanges();
        assertThat(mime.getContentType()).startsWith("multipart/");
    }
}
