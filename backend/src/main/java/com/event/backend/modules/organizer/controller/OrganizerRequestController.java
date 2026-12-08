package com.event.backend.modules.organizer.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.organizer.dto.MyOrganizerRequest;
import com.event.backend.modules.organizer.dto.OrganizerRequestCreate;
import com.event.backend.modules.organizer.dto.OrganizerRequestCreated;
import com.event.backend.modules.organizer.service.OrganizerRequestStatusService;
import com.event.backend.modules.organizer.service.OrganizerRequestSubmissionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class OrganizerRequestController {

    private final OrganizerRequestSubmissionService organizerRequestSubmissionService;
    private final OrganizerRequestStatusService organizerRequestStatusService;

    @GetMapping("/organizer-requests/me")
    public ApiResponse<MyOrganizerRequest> mine(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(organizerRequestStatusService.latestOf(userId));
    }

    @PostMapping("/organizer-requests")
    public ApiResponse<OrganizerRequestCreated> submit(@AuthenticationPrincipal UUID userId,
                                                       @Valid @RequestBody OrganizerRequestCreate form) {
        return ApiResponse.ok(organizerRequestSubmissionService.submit(userId, form));
    }
}
