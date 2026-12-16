package com.event.backend.modules.event.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.dto.EventCancel;
import com.event.backend.modules.event.dto.EventCancelResult;
import com.event.backend.modules.event.service.EventCancellationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class EventCancellationController {

    private final EventCancellationService cancellationService;
    private final com.event.backend.modules.takeover.service.TakeoverService takeover;

    @PostMapping("/events/{id}/cancel")
    public ApiResponse<EventCancelResult> cancel(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID id,
                                                 @Valid @RequestBody EventCancel form) {
        return ApiResponse.ok(cancellationService.cancel(takeover.actorForEvent(organizerId, id, "EVENT_CANCEL"), id, form.reason()));
    }
}
