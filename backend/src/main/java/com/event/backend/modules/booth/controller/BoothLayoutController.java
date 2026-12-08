package com.event.backend.modules.booth.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.booth.dto.BoothCreate;
import com.event.backend.modules.booth.dto.BoothUpdate;
import com.event.backend.modules.booth.dto.LayoutPublication;
import com.event.backend.modules.booth.dto.LayoutSave;
import com.event.backend.modules.booth.dto.OrganizerBooth;
import com.event.backend.modules.booth.dto.OrganizerZone;
import com.event.backend.modules.booth.dto.ZoneCreate;
import com.event.backend.modules.booth.dto.ZoneUpdate;
import com.event.backend.modules.booth.service.EventBoothService;
import com.event.backend.modules.booth.service.EventLayoutService;
import com.event.backend.modules.booth.service.EventZoneService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig และเช็กว่าเป็นเจ้าของ Event ใน service */
@RestController
@RequestMapping("/events/{eventId}")
@RequiredArgsConstructor
public class BoothLayoutController {

    private final EventZoneService eventZoneService;
    private final EventBoothService eventBoothService;
    private final EventLayoutService eventLayoutService;

    @GetMapping("/zones")
    public ApiResponse<List<OrganizerZone>> listZone(@AuthenticationPrincipal UUID organizerId,
                                                     @PathVariable UUID eventId) {
        return ApiResponse.ok(eventZoneService.list(organizerId, eventId));
    }

    @PostMapping("/zones")
    public ApiResponse<OrganizerZone> createZone(@AuthenticationPrincipal UUID organizerId,
                                                 @PathVariable UUID eventId,
                                                 @Valid @RequestBody ZoneCreate form) {
        return ApiResponse.ok(eventZoneService.create(organizerId, eventId, form));
    }

    @PatchMapping("/zones/{zoneId}")
    public ApiResponse<OrganizerZone> updateZone(@AuthenticationPrincipal UUID organizerId,
                                                 @PathVariable UUID eventId, @PathVariable UUID zoneId,
                                                 @Valid @RequestBody ZoneUpdate form) {
        return ApiResponse.ok(eventZoneService.update(organizerId, eventId, zoneId, form));
    }

    @DeleteMapping("/zones/{zoneId}")
    public ApiResponse<Void> deleteZone(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID eventId,
                                        @PathVariable UUID zoneId) {
        eventZoneService.delete(organizerId, eventId, zoneId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/booths")
    public ApiResponse<List<OrganizerBooth>> listBooth(@AuthenticationPrincipal UUID organizerId,
                                                       @PathVariable UUID eventId) {
        return ApiResponse.ok(eventBoothService.list(organizerId, eventId));
    }

    @PostMapping("/booths")
    public ApiResponse<OrganizerBooth> createBooth(@AuthenticationPrincipal UUID organizerId,
                                                   @PathVariable UUID eventId,
                                                   @Valid @RequestBody BoothCreate form) {
        return ApiResponse.ok(eventBoothService.create(organizerId, eventId, form));
    }

    @PatchMapping("/booths/{boothId}")
    public ApiResponse<OrganizerBooth> updateBooth(@AuthenticationPrincipal UUID organizerId,
                                                   @PathVariable UUID eventId, @PathVariable UUID boothId,
                                                   @Valid @RequestBody BoothUpdate form) {
        return ApiResponse.ok(eventBoothService.update(organizerId, eventId, boothId, form));
    }

    @DeleteMapping("/booths/{boothId}")
    public ApiResponse<Void> deleteBooth(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID eventId,
                                         @PathVariable UUID boothId) {
        eventBoothService.delete(organizerId, eventId, boothId);
        return ApiResponse.ok(null);
    }

    @PutMapping("/layout")
    public ApiResponse<List<OrganizerBooth>> saveLayout(@AuthenticationPrincipal UUID organizerId,
                                                        @PathVariable UUID eventId,
                                                        @Valid @RequestBody LayoutSave form) {
        return ApiResponse.ok(eventLayoutService.save(organizerId, eventId, form));
    }

    @PostMapping("/publish")
    public ApiResponse<LayoutPublication> publishLayout(@AuthenticationPrincipal UUID organizerId,
                                                        @PathVariable UUID eventId) {
        return ApiResponse.ok(eventLayoutService.publish(organizerId, eventId));
    }
}
