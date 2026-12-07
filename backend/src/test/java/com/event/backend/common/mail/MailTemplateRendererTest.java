package com.event.backend.common.mail;

import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MailTemplateRendererTest {

    private final MailTemplateRenderer renderer = new MailTemplateRenderer(engine());

    private static SpringTemplateEngine engine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    private static Map<String, Object> variables(String detail) {
        return Map.of("contactName", "สมชาย", "businessName", "ร้านตัวอย่าง", "requestCode", "ORG-0012",
                "rejectTopic", "เอกสารไม่ครบ", "rejectDetail", detail);
    }

    @Test
    void approvedTemplateShowsNameBusinessAndCode() {
        String html = renderer.render("mail/organizer-approved", variables(""));

        assertThat(html).contains("ได้รับการอนุมัติ").contains("สมชาย").contains("ร้านตัวอย่าง")
                .contains("ORG-0012");
    }

    @Test
    void rejectedTemplateShowsTopicDetailAndReapplyHint() {
        String html = renderer.render("mail/organizer-rejected", variables("ขาดสำเนาบัตร"));

        assertThat(html).contains("ไม่ได้รับการอนุมัติ").contains("เอกสารไม่ครบ").contains("ขาดสำเนาบัตร")
                .contains("สมัครใหม่ได้");
    }

    @Test
    void userTextIsHtmlEscaped() {
        String html = renderer.render("mail/organizer-rejected", variables("<script>alert(1)</script>"));

        assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;");
    }
}
