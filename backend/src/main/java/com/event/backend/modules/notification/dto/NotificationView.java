package com.event.backend.modules.notification.dto;

import com.event.backend.modules.notification.entity.Notification;

import java.time.LocalDateTime;
import java.util.UUID;

public record NotificationView(UUID id, String title, String message, LocalDateTime createdAt,
                               LocalDateTime readAt, boolean read) {

    public static NotificationView from(Notification notification) {
        return new NotificationView(notification.getId(), notification.getTitle(), notification.getMessage(),
                notification.getCreatedAt(), notification.getReadAt(), notification.getReadAt() != null);
    }
}
