package com.event.backend.modules.notification.dto;

import java.util.List;

/** unreadCount คือจำนวนที่ยังไม่อ่านทั้งหมดของผู้ใช้ ไม่ขึ้นกับตัวกรองและหน้าที่ขอ */
public record NotificationPage(List<NotificationView> itemList, int page, int size, long totalElement,
                               int totalPage, long unreadCount) {
}
