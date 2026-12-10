package com.event.backend.modules.organizer.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.event.service.EventImageService;
import com.event.backend.modules.user.service.ShopImageService;
import com.event.backend.modules.organizer.dto.FilePurpose;
import com.event.backend.modules.organizer.dto.FileUploadResponse;
import com.event.backend.modules.organizer.service.FileUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class FileController {

    private final FileUploadService fileUploadService;
    private final EventImageService eventImageService;
    private final ShopImageService shopImageService;

    @PostMapping(value = "/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<FileUploadResponse> upload(@AuthenticationPrincipal UUID userId,
                                                  @RequestPart("file") MultipartFile file,
                                                  @RequestParam(name = "purpose",
                                                          defaultValue = "ORGANIZER_DOCUMENT") FilePurpose purpose) {
        return ApiResponse.ok(switch (purpose) {
            case ORGANIZER_DOCUMENT -> fileUploadService.upload(userId, file);
            case EVENT_IMAGE -> new FileUploadResponse(eventImageService.upload(userId, file));
            case SHOP_IMAGE -> new FileUploadResponse(shopImageService.upload(userId, file));
        });
    }
}
