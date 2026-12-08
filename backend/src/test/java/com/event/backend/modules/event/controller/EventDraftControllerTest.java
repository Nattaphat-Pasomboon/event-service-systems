package com.event.backend.modules.event.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.event.dto.EventCreate;
import com.event.backend.modules.event.dto.EventUpdate;
import com.event.backend.modules.event.service.EventDraftService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EventDraftControllerTest {

    private final EventDraftService service = mock(EventDraftService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new EventDraftController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID organizerId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();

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
    void createPassesTheFormOfTheSignedInOrganizer() throws Exception {
        mockMvc.perform(post("/events").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"งาน\",\"startDate\":\"2027-03-01\"}"))
                .andExpect(status().isOk());

        verify(service).create(organizerId,
                new EventCreate("งาน", null, null, LocalDate.of(2027, 3, 1), null, null));
    }

    @Test
    void createRequiresName() throws Exception {
        mockMvc.perform(post("/events").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("name")));
        verifyNoInteractions(service);
    }

    @Test
    void updatePassesOnlyTheSentField() throws Exception {
        mockMvc.perform(patch("/events/{id}", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"location\":\"เชียงใหม่\"}"))
                .andExpect(status().isOk());

        verify(service).update(organizerId, eventId, new EventUpdate(null, null, "เชียงใหม่", null, null, null));
    }

    @Test
    void updateRejectsBlankName() throws Exception {
        mockMvc.perform(patch("/events/{id}", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("name")));
        verifyNoInteractions(service);
    }
}
