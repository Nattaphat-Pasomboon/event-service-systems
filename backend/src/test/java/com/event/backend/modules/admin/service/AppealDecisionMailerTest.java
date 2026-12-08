package com.event.backend.modules.admin.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AppealDecisionMailerTest {

    private final MailService mailService = mock(MailService.class);

    @Test
    void acceptedMailCarriesAdminMessage() {
        String html = send(true, "ยอมรับคำชี้แจง");

        assertThat(html).contains("Somchai", "AP-0001", "ใช้งานได้แล้ว", "ยอมรับคำชี้แจง");
    }

    @Test
    void rejectedMailEscapesAdminMessage() {
        String html = send(false, "<script>x</script>");

        assertThat(html).contains("ไม่ได้รับการยอมรับ", "&lt;script&gt;").doesNotContain("<script>");
    }

    private String send(boolean accepted, String reason) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        new AppealDecisionMailer(mailService, new MailTemplateRenderer(engine))
                .onDecided(new AppealDecidedEvent("AP-0001", "v@example.com", "Somchai", accepted, reason));

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendHtml(eq("v@example.com"), eq("ผลการพิจารณาอุทธรณ์ AP-0001"),
                html.capture(), text.capture());
        assertThat(text.getValue()).contains("AP-0001", reason);
        return html.getValue();
    }
}
