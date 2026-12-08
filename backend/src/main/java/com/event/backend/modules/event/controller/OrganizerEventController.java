package com.event.backend.modules.event.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.dto.OrganizerEventPage;
import com.event.backend.modules.event.service.OrganizerEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig */
@RestController
@RequiredArgsConstructor
public class OrganizerEventController {

    private final OrganizerEventService organizerEventService;

    @GetMapping("/organizer/events")
    public ApiResponse<OrganizerEventPage> list(@AuthenticationPrincipal UUID organizerId,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(organizerEventService.list(organizerId, page, size));
    }
}
