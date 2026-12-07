package com.event.backend.modules.admin.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * ประวัติของบัญชี เรียงจากใหม่ไปเก่า truncated เป็น true เมื่อมีรายการ audit log เก่ากว่านี้ที่ไม่ได้แสดง
 * (แสดงล่าสุดไม่เกิน 200 รายการ)
 */
public record UserHistory(UserSummary user, List<Item> itemList, boolean truncated) {

    /**
     * type: AUDIT (จาก audit log เช่น สมัคร เข้าสู่ระบบ), SUSPENDED (ถูกระงับ), LIFTED (ปลดระงับ)
     * action เป็นชื่อการกระทำใน audit log หรือประเภทการระงับ ส่วน actorName คือผู้ดำเนินการ
     */
    public record Item(String type, String action, String detail, String actorName, LocalDateTime at) {
    }
}
