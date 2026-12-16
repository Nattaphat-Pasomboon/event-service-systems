package com.event.backend.modules.notification.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.notification.dto.NotificationPage;
import com.event.backend.modules.notification.dto.NotificationView;
import com.event.backend.modules.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** แจ้งเตือนของผู้ใช้ที่ล็อกอินเอง ทุกบทบาทใช้ได้ */
@RestController
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping("/notifications")
    public ApiResponse<NotificationPage> list(@AuthenticationPrincipal UUID userId,
                                              @RequestParam(defaultValue = "false") boolean unread,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(notificationService.list(userId, unread, page, size));
    }

    @PatchMapping("/notifications/{id}/read")
    public ApiResponse<NotificationView> markRead(@AuthenticationPrincipal UUID userId, @PathVariable UUID id) {
        return ApiResponse.ok(notificationService.markRead(userId, id));
    }

    @PatchMapping("/notifications/read-all")
    public ApiResponse<Map<String, Integer>> markAllRead(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(Map.of("updated", notificationService.markAllRead(userId)));
    }
}
