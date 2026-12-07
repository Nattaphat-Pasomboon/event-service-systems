package com.event.backend.modules.event.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.dto.EventSubmissionResponse;
import com.event.backend.modules.event.service.EventSubmissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class EventSubmissionController {

    private final EventSubmissionService eventSubmissionService;

    /** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig และเช็กว่าเป็นเจ้าของ Event ใน service */
    @PostMapping("/events/{id}/submissions")
    public ApiResponse<EventSubmissionResponse> submit(@AuthenticationPrincipal UUID organizerId,
                                                       @PathVariable UUID id) {
        return ApiResponse.ok(eventSubmissionService.submit(organizerId, id));
    }
}
