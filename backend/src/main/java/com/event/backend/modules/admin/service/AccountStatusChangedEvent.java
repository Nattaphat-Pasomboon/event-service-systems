package com.event.backend.modules.admin.service;

import com.event.backend.modules.admin.entity.AccountSuspension;

/** type และ reason เป็น null เมื่อเป็นการเปิดใช้งาน */
public record AccountStatusChangedEvent(String email, String displayName,
                                        AccountSuspension.Type type, String reason) {

    public boolean suspended() {
        return type != null;
    }
}
