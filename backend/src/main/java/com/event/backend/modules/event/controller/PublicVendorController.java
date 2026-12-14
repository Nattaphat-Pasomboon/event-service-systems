package com.event.backend.modules.event.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.dto.PublicVendor;
import com.event.backend.modules.event.service.PublicVendorSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class PublicVendorController {

    private final PublicVendorSearchService publicVendorSearchService;

    @GetMapping("/public/events/{id}/vendors")
    public ApiResponse<List<PublicVendor>> search(@PathVariable UUID id,
                                                  @RequestParam(required = false) String q) {
        return ApiResponse.ok(publicVendorSearchService.search(id, q));
    }
}
