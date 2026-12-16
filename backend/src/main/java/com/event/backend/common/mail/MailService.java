package com.event.backend.common.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * ส่งอีเมลผ่าน SMTP ที่ตั้งใน spring.mail.* (dev ใช้ container mailpit, ของจริงใช้เช่น Gmail)
 * ถ้าส่งไม่สำเร็จจะโยน MailException ผู้เรียกเป็นคนตัดสินว่าจะกระทบงานของตนหรือไม่
 */
@Slf4j
@Service
public class MailService {

    private final JavaMailSender mailSender;
    private final String from;
    private final ApplicationEventPublisher publisher;

    public MailService(JavaMailSender mailSender, @Value("${app.mail.from}") String from,
                       ApplicationEventPublisher publisher) {
        this.mailSender = mailSender;
        this.from = from;
        this.publisher = publisher;
    }

    public void send(String to, String subject, String text) {
        announce(to, subject, text, null);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        mailSender.send(message);
    }

    /** แจ้งเตือนบนเว็บบันทึกก่อนส่ง SMTP จึงอยู่แม้ SMTP ล้ม ส่วนที่รับต่อพังต้องไม่ขวางการส่งอีเมล */
    private void announce(String to, String subject, String text, UUID userId) {
        try {
            publisher.publishEvent(new MailSent(to, subject, text, userId));
        } catch (RuntimeException failure) {
            log.warn("Publishing mail event '{}' failed", subject, failure);
        }
    }

    /** ส่งแบบ HTML พร้อมข้อความล้วนสำรอง สำหรับโปรแกรมอ่านเมลที่ไม่แสดง HTML */
    public void sendHtml(String to, String subject, String html, String plainText) {
        sendHtml(to, subject, html, plainText, null);
    }

    /** userId คือเจ้าของแจ้งเตือนบนเว็บเมื่อ to ไม่ใช่อีเมลล็อกอินของเขา */
    public void sendHtml(String to, String subject, String html, String plainText, UUID userId) {
        announce(to, subject, plainText, userId);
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
