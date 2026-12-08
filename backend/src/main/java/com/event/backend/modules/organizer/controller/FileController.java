package com.event.backend.modules.organizer.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.organizer.dto.FileUploadResponse;
import com.event.backend.modules.organizer.service.FileUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class FileController {

    private final FileUploadService fileUploadService;

    @PostMapping(value = "/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<FileUploadResponse> upload(@AuthenticationPrincipal UUID userId,
                                                  @RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(fileUploadService.upload(userId, file));
    }
}
