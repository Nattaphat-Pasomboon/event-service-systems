package com.event.backend.modules.refund.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.refund.dto.RefundSlipResponse;
import com.event.backend.modules.refund.service.RefundSlipService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class RefundSlipController {

    private final RefundSlipService refundSlipService;

    @PostMapping(path = "/disputes/{id}/refund-slip", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<RefundSlipResponse> upload(@AuthenticationPrincipal UUID userId, @PathVariable UUID id,
                                                  @RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(refundSlipService.upload(userId, id, file));
    }
}
