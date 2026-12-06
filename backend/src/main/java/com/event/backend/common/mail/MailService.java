package com.event.backend.common.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/**
 * ส่งอีเมลผ่าน SMTP ที่ตั้งใน spring.mail.* (dev ใช้ container mailpit, ของจริงใช้เช่น Gmail)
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

    /** ส่งแบบ HTML พร้อมข้อความล้วนสำรอง สำหรับโปรแกรมอ่านเมลที่ไม่แสดง HTML */
    public void sendHtml(String to, String subject, String html, String plainText) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(plainText, html);
        } catch (MessagingException ex) {
            throw new MailPreparationException("สร้างอีเมลไม่สำเร็จ", ex);
        }
        mailSender.send(message);
    }
}
