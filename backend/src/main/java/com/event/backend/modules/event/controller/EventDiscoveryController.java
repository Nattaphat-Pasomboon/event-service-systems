package com.event.backend.modules.event.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.dto.EventListingDetail;
import com.event.backend.modules.event.dto.EventListingPage;
import com.event.backend.modules.event.dto.FloorPlan;
import com.event.backend.modules.event.service.EventDiscoveryService;
import com.event.backend.modules.event.service.FloorPlanService;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.servlet.http.HttpServletRequest;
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
    private final FloorPlanService floorPlanService;

    /** /public/events คือชื่อตาม REQ-36 ใช้ตัวเดียวกับ /events */
    @GetMapping({"/events", "/public/events"})
    public ApiResponse<EventListingPage> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(eventDiscoveryService.search(q, date, category, page, size));
    }

    /** ผังสาธารณะ /public/events/{id}/layout (REQ-37) เห็นเท่าผู้เยี่ยมชมเสมอ แม้ล็อกอินเป็นผู้ค้า */
    @GetMapping("/public/events/{id}/layout")
    public ApiResponse<FloorPlan> publicLayout(@PathVariable UUID id) {
        return ApiResponse.ok(floorPlanService.view(id, false));
    }

    @GetMapping("/events/{id}/floor-plan")
    public ApiResponse<FloorPlan> floorPlan(@PathVariable UUID id, HttpServletRequest request) {
        // ผู้ค้าที่ถูกระงับไม่มี role จึงเห็นเท่าคนทั่วไป
        return ApiResponse.ok(floorPlanService.view(id, request.isUserInRole(UserAccount.Role.VENDOR.name())));
    }

    @GetMapping({"/events/{id}", "/public/events/{id}"})
    public ApiResponse<EventListingDetail> detail(@PathVariable UUID id) {
        return ApiResponse.ok(eventDiscoveryService.detail(id));
    }
}
