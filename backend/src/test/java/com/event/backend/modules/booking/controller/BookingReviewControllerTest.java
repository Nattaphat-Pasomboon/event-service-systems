package com.event.backend.modules.booking.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.booking.dto.BookingDecision;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.service.BookingReviewService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingReviewControllerTest {

    private final BookingReviewService service = mock(BookingReviewService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new BookingReviewController(service, com.event.backend.modules.takeover.TakeoverStub.passThrough()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID organizerId = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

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
    void listPassesFilterAndPage() throws Exception {
        mockMvc.perform(get("/events/{id}/bookings", id)).andExpect(status().isOk());
        mockMvc.perform(get("/events/{id}/bookings", id)
                        .param("status", "PENDING_APPROVAL").param("page", "1").param("size", "5"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/events/{id}/bookings", id).param("unallocated", "true"))
                .andExpect(status().isOk());

        verify(service).list(organizerId, id, null, false, 0, 20);
        verify(service).list(organizerId, id, Booking.Status.PENDING_APPROVAL, false, 1, 5);
        verify(service).list(organizerId, id, null, true, 0, 20);
    }

    @Test
    void listRejectsUnknownStatus() throws Exception {
        mockMvc.perform(get("/events/{id}/bookings", id).param("status", "BOGUS"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void decidePassesDecisionAndReason() throws Exception {
        mockMvc.perform(patch("/bookings/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"reason\":\"เต็ม\"}"))
                .andExpect(status().isOk());

        verify(service).decide(organizerId, id, new BookingDecision(BookingDecision.Decision.REJECT, "เต็ม"));
    }

    @Test
    void decideValidatesBody() throws Exception {
        for (String body : List.of("{}", "{\"decision\":\"MAYBE\"}",
                "{\"decision\":\"REJECT\",\"reason\":\"" + "ก".repeat(501) + "\"}")) {
            mockMvc.perform(patch("/bookings/{id}", id).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }
}
