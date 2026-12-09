package com.event.backend.modules.invoice.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.invoice.dto.InvoiceCreate;
import com.event.backend.modules.invoice.dto.InvoiceView;
import com.event.backend.modules.invoice.service.InvoiceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig และเช็กว่าเป็นเจ้าของ Event ใน service */
@RestController
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService invoiceService;

    @PostMapping("/invoices")
    public ApiResponse<InvoiceView> issue(@AuthenticationPrincipal UUID organizerId,
                                          @Valid @RequestBody InvoiceCreate form) {
        return ApiResponse.ok(invoiceService.issue(organizerId, form.bookingId()));
    }
}
