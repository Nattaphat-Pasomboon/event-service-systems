package com.event.backend.common.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * ส่งอีเมลข้อความล้วนผ่าน SMTP ที่ตั้งใน spring.mail.* (dev ใช้ container mailpit)
 * ถ้าส่งไม่สำเร็จจะโยน MailException ผู้เรียกเป็นคนตัดสินว่าจะกระทบงานของตนหรือไม่
 */
@Service
public class MailService {

    private final JavaMailSender mailSender;
    private final String from;

    public MailService(JavaMailSender mailSender, @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    public void send(String to, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        mailSender.send(message);
    }
}
