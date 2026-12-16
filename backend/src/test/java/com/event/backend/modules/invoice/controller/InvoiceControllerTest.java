package com.event.backend.modules.invoice.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.invoice.service.InvoiceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InvoiceControllerTest {

    private final InvoiceService service = mock(InvoiceService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new InvoiceController(service,
            org.mockito.Mockito.mock(com.event.backend.modules.invoice.service.InvoiceQueryService.class),
            com.event.backend.modules.takeover.TakeoverStub.passThrough()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID organizerId = UUID.randomUUID();

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(organizerId, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void issuePassesOrganizerAndBooking() throws Exception {
        UUID bookingId = UUID.randomUUID();

        mockMvc.perform(post("/invoices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + bookingId + "\"}"))
                .andExpect(status().isOk());

        verify(service).issue(organizerId, bookingId);
    }

    @Test
    void issueValidatesBody() throws Exception {
        for (String body : List.of("{}", "{\"bookingId\":null}", "{\"bookingId\":\"not-a-uuid\"}")) {
            mockMvc.perform(post("/invoices").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }
}
