package com.event.backend.modules.invoice.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.invoice.dto.OrganizerProfileForm;
import com.event.backend.modules.invoice.dto.OrganizerProfileView;
import com.event.backend.modules.invoice.service.OrganizerProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** /organizer/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig อยู่แล้ว */
@RestController
@RequiredArgsConstructor
public class OrganizerProfileController {

    private final OrganizerProfileService organizerProfileService;

    @GetMapping("/organizer/profile")
    public ApiResponse<OrganizerProfileView> get(@AuthenticationPrincipal UUID organizerId) {
        return ApiResponse.ok(organizerProfileService.get(organizerId));
    }

    @PutMapping("/organizer/profile")
    public ApiResponse<OrganizerProfileView> update(@AuthenticationPrincipal UUID organizerId,
                                                    @Valid @RequestBody OrganizerProfileForm form) {
        return ApiResponse.ok(organizerProfileService.update(organizerId, form));
    }
}
