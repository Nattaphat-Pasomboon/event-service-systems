package com.event.backend.modules.penalty.service;

import com.event.backend.modules.user.entity.UserAccount;

import java.time.LocalDateTime;

/** ค่าที่อีเมลต้องใช้ เก็บตั้งแต่ยังอยู่ใน transaction เพราะส่งหลัง commit ทุกชนิดส่งหาผู้ค้า */
public record PenaltyNotice(Type type, String recipientEmail, String recipientName, int noShowCount,
                            LocalDateTime bannedUntil, String reason) {

    public enum Type { WARNING, APPEAL_REQUIRED, BANNED, BAN_LIFTED, APPEAL_ACCEPTED, APPEAL_REJECTED }

    static PenaltyNotice of(Type type, UserAccount vendor, int noShowCount, LocalDateTime bannedUntil,
                            String reason) {
        return new PenaltyNotice(type, vendor.getEmail(), vendor.getDisplayName(), noShowCount, bannedUntil,
                reason == null ? "" : reason);
    }
}
