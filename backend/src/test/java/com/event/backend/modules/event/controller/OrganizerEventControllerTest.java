package com.event.backend.modules.event.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.event.service.OrganizerEventService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrganizerEventControllerTest {

    private final OrganizerEventService service = mock(OrganizerEventService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new OrganizerEventController(service))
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
    void listUsesSignedInOrganizerAndDefaultPage() throws Exception {
        mockMvc.perform(get("/organizer/events")).andExpect(status().isOk());

        verify(service).list(organizerId, 0, 20);
    }

    @Test
    void listPassesRequestedPage() throws Exception {
        mockMvc.perform(get("/organizer/events").param("page", "2").param("size", "5")).andExpect(status().isOk());

        verify(service).list(organizerId, 2, 5);
    }

    @Test
    void listRejectsPageThatIsNotNumber() throws Exception {
        mockMvc.perform(get("/organizer/events").param("page", "x")).andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }
}
