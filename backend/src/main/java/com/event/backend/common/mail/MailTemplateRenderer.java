package com.event.backend.common.mail;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import java.util.Map;

/** แปลง template ใน resources/templates/ เป็น HTML ค่าที่ใส่ด้วย th:text ถูก escape ให้อัตโนมัติ */
@Component
@RequiredArgsConstructor
public class MailTemplateRenderer {

    private final ITemplateEngine templateEngine;

    public String render(String template, Map<String, Object> variables) {
        Context context = new Context();
        context.setVariables(variables);
        return templateEngine.process(template, context);
    }
}
