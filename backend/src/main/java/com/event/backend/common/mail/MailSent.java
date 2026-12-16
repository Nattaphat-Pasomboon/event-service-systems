package com.event.backend.common.mail;

import java.util.UUID;

/**
 * เผยแพร่ทุกครั้งที่ MailService จะส่งอีเมล ให้ส่วนอื่นรับไปทำต่อ (เช่นแจ้งเตือนบนเว็บ) โดย MailService ไม่ต้องรู้จัก
 * userId ระบุเมื่ออีเมลส่งไปที่อีเมลอื่นที่ไม่ใช่อีเมลล็อกอินของเจ้าของเรื่อง (เช่นอีเมลติดต่อในคำขอ) */
public record MailSent(String to, String subject, String text, UUID userId) {

    /** ไม่ระบุบัญชี ให้หาบัญชีจากอีเมลผู้รับ */
    public MailSent(String to, String subject, String text) {
        this(to, subject, text, null);
    }
}
