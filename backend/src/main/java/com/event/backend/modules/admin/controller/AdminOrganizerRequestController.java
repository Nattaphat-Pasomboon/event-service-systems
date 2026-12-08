package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.OrganizerChecklist;
import com.event.backend.modules.admin.dto.OrganizerDecisionRequest;
import com.event.backend.modules.admin.dto.OrganizerDecisionResponse;
import com.event.backend.modules.admin.dto.OrganizerRequestDetail;
import com.event.backend.modules.admin.dto.OrganizerRequestPage;
import com.event.backend.modules.admin.service.AdminOrganizerRequestService;
import com.event.backend.modules.admin.service.OrganizerDecisionService;
import com.event.backend.modules.admin.service.OrganizerDocumentDownloadService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class AdminOrganizerRequestController {

    private final AdminOrganizerRequestService adminOrganizerRequestService;
    private final OrganizerDocumentDownloadService organizerDocumentDownloadService;
    private final OrganizerDecisionService organizerDecisionService;

    @GetMapping("/admin/organizer-requests")
    public ApiResponse<OrganizerRequestPage> list(@RequestParam(defaultValue = "pending") String status,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(adminOrganizerRequestService.list(status, page, size));
    }

    @GetMapping("/admin/organizer-requests/{id}")
    public ApiResponse<OrganizerRequestDetail> detail(@PathVariable UUID id) {
        return ApiResponse.ok(adminOrganizerRequestService.detail(id));
    }

    @PutMapping("/admin/organizer-requests/{id}/checklist")
    public ApiResponse<OrganizerRequestDetail> updateChecklist(@AuthenticationPrincipal UUID adminId,
                                                               @PathVariable UUID id,
                                                               @Valid @RequestBody OrganizerChecklist checklist) {
        return ApiResponse.ok(adminOrganizerRequestService.updateChecklist(adminId, id, checklist));
    }

    @PatchMapping("/admin/organizer-requests/{id}")
    public ApiResponse<OrganizerDecisionResponse> decide(@AuthenticationPrincipal UUID adminId,
                                                         @PathVariable UUID id,
                                                         @Valid @RequestBody OrganizerDecisionRequest decision) {
        return ApiResponse.ok(organizerDecisionService.decide(adminId, id, decision));
    }

    @GetMapping("/admin/organizer-requests/{id}/documents/{documentId}")
    public ResponseEntity<byte[]> document(@AuthenticationPrincipal UUID adminId,
                                           @PathVariable UUID id, @PathVariable UUID documentId) {
        OrganizerDocumentDownloadService.DocumentFile file =
                organizerDocumentDownloadService.download(adminId, id, documentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(file.name()).build().toString())
                .cacheControl(CacheControl.noStore())
                .body(file.content());
    }
}
