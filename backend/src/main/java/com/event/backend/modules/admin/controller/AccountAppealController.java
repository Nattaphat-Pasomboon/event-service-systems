package com.event.backend.modules.admin.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.admin.dto.AppealSubmitted;
import com.event.backend.modules.admin.dto.MyAppealView;
import com.event.backend.modules.admin.service.AppealSubmissionService;
import com.event.backend.modules.admin.service.MyAppealService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/** ฝั่งผู้ใช้ที่ถูกระงับ ดูเหตุผลที่ถูกระงับจาก GET /me */
@RestController
@RequiredArgsConstructor
public class AccountAppealController {

    private final AppealSubmissionService appealSubmissionService;
    private final MyAppealService myAppealService;

    @PostMapping(value = "/appeals", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<AppealSubmitted> submit(@AuthenticationPrincipal UUID userId,
                                               @RequestParam("reason") String reason,
                                               @RequestPart(name = "files", required = false)
                                               List<MultipartFile> files) {
        return ApiResponse.ok(appealSubmissionService.submit(userId, reason, files));
    }

    @GetMapping("/me/appeals")
    public ApiResponse<List<MyAppealView>> mine(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(myAppealService.list(userId));
    }
}
