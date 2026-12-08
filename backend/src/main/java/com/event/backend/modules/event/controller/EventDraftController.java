package com.event.backend.modules.event.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.dto.EventCreate;
import com.event.backend.modules.event.dto.EventUpdate;
import com.event.backend.modules.event.dto.OrganizerEvent;
import com.event.backend.modules.event.service.EventDraftService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig และเช็กว่าเป็นเจ้าของ Event ใน service */
@RestController
@RequiredArgsConstructor
public class EventDraftController {

    private final EventDraftService eventDraftService;

    @PostMapping("/events")
    public ApiResponse<OrganizerEvent> create(@AuthenticationPrincipal UUID organizerId,
                                              @Valid @RequestBody EventCreate form) {
        return ApiResponse.ok(eventDraftService.create(organizerId, form));
    }

    @PatchMapping("/events/{id}")
    public ApiResponse<OrganizerEvent> update(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID id,
                                              @Valid @RequestBody EventUpdate form) {
        return ApiResponse.ok(eventDraftService.update(organizerId, id, form));
    }
}
