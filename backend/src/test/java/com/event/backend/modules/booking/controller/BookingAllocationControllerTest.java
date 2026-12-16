package com.event.backend.modules.booking.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.booking.service.BookingAllocationService;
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

class BookingAllocationControllerTest {

    private final BookingAllocationService service = mock(BookingAllocationService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new BookingAllocationController(service, com.event.backend.modules.takeover.TakeoverStub.passThrough()))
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
    void allocatePassesBookingAndBooth() throws Exception {
        UUID boothId = UUID.randomUUID();

        mockMvc.perform(post("/bookings/{id}/allocate", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boothId\":\"" + boothId + "\"}"))
                .andExpect(status().isOk());

        verify(service).allocate(organizerId, id, boothId);
    }

    @Test
    void allocateValidatesBody() throws Exception {
        for (String body : List.of("{}", "{\"boothId\":null}", "{\"boothId\":\"not-a-uuid\"}")) {
            mockMvc.perform(post("/bookings/{id}/allocate", id).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }
}
