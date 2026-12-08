package com.event.backend.modules.refund.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.refund.dto.RefundSlipResponse;
import com.event.backend.modules.refund.service.RefundSlipService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RefundSlipControllerTest {

    private final RefundSlipService service = mock(RefundSlipService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new RefundSlipController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID disputeId = UUID.randomUUID();

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void passesAuthenticatedUserAndFilePartToService() throws Exception {
        UUID userId = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userId, null, List.of()));
        when(service.upload(eq(userId), eq(disputeId), any()))
                .thenReturn(new RefundSlipResponse(disputeId, "TX-0001", LocalDateTime.now()));

        // userId ใน query ต้องไม่มีผล ใช้ของคนที่ล็อกอินเท่านั้น
        mockMvc.perform(multipart("/disputes/{id}/refund-slip", disputeId)
                        .file(new MockMultipartFile("file", new byte[]{1}))
                        .param("userId", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("TX-0001"));
    }

    @Test
    void rejectsRequestWithoutFilePart() throws Exception {
        mockMvc.perform(multipart("/disputes/{id}/refund-slip", disputeId)
                        .file(new MockMultipartFile("slip", new byte[]{1})))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
