package com.event.backend.modules.invoice.controller;

import com.event.backend.common.response.ApiResponse;
import com.event.backend.modules.invoice.dto.InvoiceCreate;
import com.event.backend.modules.invoice.dto.InvoiceDetail;
import com.event.backend.modules.invoice.dto.InvoicePage;
import com.event.backend.modules.invoice.dto.InvoiceView;
import com.event.backend.modules.invoice.service.InvoiceQueryService;
import com.event.backend.modules.invoice.service.InvoiceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** จำกัดสิทธิ์ ORGANIZER ใน SecurityConfig และเช็กว่าเป็นเจ้าของ Event ใน service */
@RestController
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final InvoiceQueryService invoiceQueryService;
    private final com.event.backend.modules.takeover.service.TakeoverService takeover;

    @GetMapping("/invoices/{id}")
    public ApiResponse<InvoiceDetail> get(@AuthenticationPrincipal UUID userId, @PathVariable UUID id) {
        return ApiResponse.ok(invoiceQueryService.get(userId, id));
    }

    @GetMapping("/vendor/invoices")
    public ApiResponse<InvoicePage> listOfVendor(@AuthenticationPrincipal UUID vendorId,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(invoiceQueryService.listOfVendor(vendorId, page, size));
    }

    @PostMapping("/invoices")
    public ApiResponse<InvoiceView> issue(@AuthenticationPrincipal UUID organizerId,
                                          @Valid @RequestBody InvoiceCreate form) {
        return ApiResponse.ok(invoiceService.issue(takeover.actorForInvoiceOfBooking(organizerId, form.bookingId(), "INVOICE_ISSUE"),
                form.bookingId()));
    }
}
