package com.event.backend.modules.event.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.dto.EventStatusResult;
import com.event.backend.modules.event.service.EventLifecycleService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class EventLifecycleController {

    private final EventLifecycleService lifecycleService;

    @PostMapping("/events/{id}/close")
    public ApiResponse<EventStatusResult> close(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID id) {
        return ApiResponse.ok(lifecycleService.close(organizerId, id));
    }

    @PostMapping("/events/{id}/complete")
    public ApiResponse<EventStatusResult> complete(@AuthenticationPrincipal UUID organizerId,
                                                   @PathVariable UUID id) {
        return ApiResponse.ok(lifecycleService.complete(organizerId, id));
    }
}
