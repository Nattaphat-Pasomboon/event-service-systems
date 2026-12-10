package com.event.backend.modules.event.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.dto.EventListingDetail;
import com.event.backend.modules.event.dto.EventListingPage;
import com.event.backend.modules.event.service.EventDiscoveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class EventDiscoveryController {

    private final EventDiscoveryService eventDiscoveryService;

    @GetMapping("/events")
    public ApiResponse<EventListingPage> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(eventDiscoveryService.search(q, date, category, page, size));
    }

    @GetMapping("/events/{id}")
    public ApiResponse<EventListingDetail> detail(@PathVariable UUID id) {
        return ApiResponse.ok(eventDiscoveryService.detail(id));
    }
}
