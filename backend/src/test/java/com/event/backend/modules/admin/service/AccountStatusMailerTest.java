package com.event.backend.modules.admin.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import com.event.backend.modules.admin.entity.AccountSuspension;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AccountStatusMailerTest {

    private final MailService mailService = mock(MailService.class);

    @Test
    void suspensionMailEscapesReason() {
        String html = send(new AccountStatusChangedEvent("v@example.com", "Somchai",
                AccountSuspension.Type.PERMANENT, "<script>x</script>"), "บัญชีของคุณถูกระงับ");

        assertThat(html).contains("Somchai", "ถาวร", "&lt;script&gt;").doesNotContain("<script>");
    }

    @Test
    void reactivationMail() {
        String html = send(new AccountStatusChangedEvent("v@example.com", "Somchai", null, null),
                "บัญชีของคุณเปิดใช้งานแล้ว");

        assertThat(html).contains("Somchai", "ใช้งานระบบได้ตามปกติ");
    }

    private String send(AccountStatusChangedEvent event, String subject) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        new AccountStatusMailer(mailService, new MailTemplateRenderer(engine)).onChanged(event);

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendHtml(eq("v@example.com"), eq(subject), html.capture(), anyString());
        return html.getValue();
    }
}
