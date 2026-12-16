package com.event.backend.modules.payment.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.payment.dto.PaymentPage;
import com.event.backend.modules.payment.dto.PaymentVerify;
import com.event.backend.modules.payment.dto.PaymentView;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.service.PaymentService;
import com.event.backend.modules.payment.service.PaymentSlipService;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.UUID;

/** สิทธิ์ตามบทบาทกำหนดใน SecurityConfig ส่วนความเป็นเจ้าของตรวจใน service */
@RestController
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final PaymentSlipService slipService;
    private final com.event.backend.modules.takeover.service.TakeoverService takeover;

    @PostMapping(path = "/invoices/{id}/payments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<PaymentView> submit(@AuthenticationPrincipal UUID vendorId, @PathVariable UUID id,
                                           @RequestParam BigDecimal amount,
                                           @RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(paymentService.submit(vendorId, id, amount, file));
    }

    @GetMapping("/vendor/payments")
    public ApiResponse<PaymentPage> listOfVendor(@AuthenticationPrincipal UUID vendorId,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(paymentService.listOfVendor(vendorId, page, size));
    }

    @GetMapping("/organizer/payments")
    public ApiResponse<PaymentPage> list(@AuthenticationPrincipal UUID organizerId,
                                         @RequestParam(required = false) Payment.Status status,
                                         @RequestParam(required = false) UUID eventId,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        if (eventId == null) {
            return ApiResponse.ok(paymentService.list(takeover.requireOrganizerScope(organizerId), status, page, size));
        }
        return ApiResponse.ok(paymentService.listOfEvent(
                takeover.actorForEvent(organizerId, eventId, "PAYMENT_LIST"), eventId, status, page, size));
    }

    /** คืนไฟล์สลิปตรง ๆ ไม่ห่อ ApiResponse ห้าม cache เพราะมีข้อมูลบัญชีธนาคาร */
    @GetMapping("/payments/{id}/slip")
    public ResponseEntity<byte[]> slip(@AuthenticationPrincipal UUID userId, @PathVariable UUID id) {
        PaymentSlipService.Slip slip = slipService.open(takeover.actorForPayment(userId, id, "PAYMENT_SLIP_VIEW"), id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(slip.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("slip-" + id + "." + slip.extension()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(slip.content());
    }

    @PatchMapping("/payments/{id}/verify")
    public ApiResponse<PaymentView> verify(@AuthenticationPrincipal UUID organizerId, @PathVariable UUID id,
                                           @Valid @RequestBody PaymentVerify form) {
        return ApiResponse.ok(paymentService.verify(takeover.actorForPayment(organizerId, id, "PAYMENT_VERIFY"), id, form));
    }
}
