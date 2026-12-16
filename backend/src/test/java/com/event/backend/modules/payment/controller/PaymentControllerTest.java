package com.event.backend.modules.payment.controller;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.payment.dto.PaymentPage;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.service.PaymentService;
import com.event.backend.modules.payment.service.PaymentSlipService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static com.event.backend.modules.payment.PaymentFixture.PNG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentControllerTest {

    private final PaymentService paymentService = mock(PaymentService.class);
    private final PaymentSlipService slipService = mock(PaymentSlipService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new PaymentController(paymentService, slipService, com.event.backend.modules.takeover.TakeoverStub.passThrough()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID userId = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userId, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void submitPassesVendorInvoiceAmountAndFile() throws Exception {
        mockMvc.perform(multipart("/invoices/{id}/payments", id)
                        .file(new MockMultipartFile("file", "slip.png", "image/png", PNG))
                        .param("amount", "1500.50"))
                .andExpect(status().isOk());

        ArgumentCaptor<org.springframework.web.multipart.MultipartFile> file =
                ArgumentCaptor.forClass(org.springframework.web.multipart.MultipartFile.class);
        verify(paymentService).submit(org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq(id),
                org.mockito.ArgumentMatchers.eq(new BigDecimal("1500.50")), file.capture());
        assertThat(file.getValue().getBytes()).isEqualTo(PNG);
    }

    @Test
    void submitNeedsAmountAndFile() throws Exception {
        mockMvc.perform(multipart("/invoices/{id}/payments", id)
                        .file(new MockMultipartFile("file", "slip.png", "image/png", PNG)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(multipart("/invoices/{id}/payments", id).param("amount", "1500"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(multipart("/invoices/{id}/payments", id)
                        .file(new MockMultipartFile("file", "slip.png", "image/png", PNG))
                        .param("amount", "abc"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(paymentService);
    }

    @Test
    void submitRejectsBadInvoiceId() throws Exception {
        mockMvc.perform(multipart("/invoices/{id}/payments", "not-a-uuid")
                        .file(new MockMultipartFile("file", "slip.png", "image/png", PNG))
                        .param("amount", "1500"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(paymentService);
    }

    @Test
    void verifyPassesOrganizerPaymentAndBody() throws Exception {
        mockMvc.perform(patch("/payments/{id}/verify", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"reason\":\"ยอดไม่ตรง\",\"verifiedAmount\":1000.50}"))
                .andExpect(status().isOk());

        ArgumentCaptor<com.event.backend.modules.payment.dto.PaymentVerify> form =
                ArgumentCaptor.forClass(com.event.backend.modules.payment.dto.PaymentVerify.class);
        verify(paymentService).verify(org.mockito.ArgumentMatchers.eq(userId),
                org.mockito.ArgumentMatchers.eq(id), form.capture());
        assertThat(form.getValue().decision())
                .isEqualTo(com.event.backend.modules.payment.dto.PaymentVerify.Decision.REJECT);
        assertThat(form.getValue().reason()).isEqualTo("ยอดไม่ตรง");
        assertThat(form.getValue().verifiedAmount()).isEqualByComparingTo("1000.50");
    }

    @Test
    void verifyValidatesBody() throws Exception {
        for (String body : List.of("{}", "{\"decision\":null}", "{\"decision\":\"MAYBE\"}",
                "{\"decision\":\"CONFIRM\",\"verifiedAmount\":-1}",
                "{\"decision\":\"CONFIRM\",\"verifiedAmount\":10.123}",
                "{\"decision\":\"CONFIRM\",\"verifiedAmount\":123456789.00}",
                "{\"decision\":\"REJECT\",\"reason\":\"" + "ก".repeat(501) + "\"}")) {
            mockMvc.perform(patch("/payments/{id}/verify", id).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(paymentService);
    }

    @Test
    void verifyShowsServiceErrorStatus() throws Exception {
        when(paymentService.verify(any(), any(), any()))
                .thenThrow(new BusinessException(HttpStatus.CONFLICT, "สลิปนี้ตรวจแล้ว"));

        mockMvc.perform(patch("/payments/{id}/verify", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"CONFIRM\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void listUsesDefaultsAndFilters() throws Exception {
        when(paymentService.list(any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(new PaymentPage(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/organizer/payments")).andExpect(status().isOk());
        mockMvc.perform(get("/organizer/payments").param("status", "PENDING").param("page", "2").param("size", "5"))
                .andExpect(status().isOk());

        verify(paymentService).list(userId, null, 0, 20);
        verify(paymentService).list(userId, Payment.Status.PENDING, 2, 5);
    }

    @Test
    void listRejectsUnknownStatus() throws Exception {
        mockMvc.perform(get("/organizer/payments").param("status", "REFUNDED")).andExpect(status().isBadRequest());

        verifyNoInteractions(paymentService);
    }

    @Test
    void slipIsServedAsPrivateInlineFileThatBrowsersMustNotSniff() throws Exception {
        when(slipService.open(userId, id)).thenReturn(new PaymentSlipService.Slip(PNG, "image/png", "png"));

        mockMvc.perform(get("/payments/{id}/slip", id))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(PNG))
                .andExpect(header().string("Content-Disposition", "inline; filename=\"slip-" + id + ".png\""))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void slipOfSomeoneElseIsNotFound() throws Exception {
        when(slipService.open(userId, id)).thenThrow(new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบสลิป"));

        mockMvc.perform(get("/payments/{id}/slip", id)).andExpect(status().isNotFound());
    }
}
