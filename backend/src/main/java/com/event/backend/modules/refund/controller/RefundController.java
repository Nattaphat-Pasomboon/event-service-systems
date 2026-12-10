package com.event.backend.modules.refund.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.refund.dto.RefundPage;
import com.event.backend.modules.refund.dto.RefundView;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.service.RefundService;
import com.event.backend.modules.refund.service.RefundViewSlipService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/** สิทธิ์ตามบทบาทกำหนดใน SecurityConfig ส่วนความเป็นเจ้าของตรวจใน service */
@RestController
@RequiredArgsConstructor
public class RefundController {

    private final RefundService refundService;
    private final RefundViewSlipService slipService;

    @GetMapping("/organizer/refunds")
    public ApiResponse<RefundPage> list(@AuthenticationPrincipal UUID organizerId,
                                        @RequestParam(required = false) Refund.Status status,
                                        @RequestParam(required = false) UUID eventId,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(refundService.list(organizerId, status, eventId, page, size));
    }

    @GetMapping("/vendor/refunds")
    public ApiResponse<RefundPage> mine(@AuthenticationPrincipal UUID vendorId,
                                        @RequestParam(required = false) Refund.Status status,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(refundService.listForVendor(vendorId, status, page, size));
    }

    @PostMapping(path = "/refunds/{id}/complete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<RefundView> complete(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID id,
                                            @RequestPart("file") MultipartFile file,
                                            @RequestParam(required = false) String note) {
        return ApiResponse.ok(refundService.complete(organizerId, id, file, note));
    }

    /** คืนไฟล์สลิปตรง ๆ ไม่ห่อ ApiResponse ห้าม cache เพราะมีข้อมูลบัญชีธนาคาร */
    @GetMapping("/refunds/{id}/slip")
    public ResponseEntity<byte[]> slip(@AuthenticationPrincipal UUID userId, @PathVariable UUID id) {
        RefundViewSlipService.Slip slip = slipService.open(userId, id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(slip.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("refund-slip-" + id + "." + slip.extension()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(slip.content());
    }
}
