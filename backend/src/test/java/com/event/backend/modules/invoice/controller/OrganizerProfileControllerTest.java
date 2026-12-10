package com.event.backend.modules.invoice.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.invoice.dto.OrganizerProfileForm;
import com.event.backend.modules.invoice.dto.OrganizerProfileView;
import com.event.backend.modules.invoice.service.OrganizerProfileService;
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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrganizerProfileControllerTest {

    private final OrganizerProfileService service = mock(OrganizerProfileService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new OrganizerProfileController(service))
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
    void getReturnsOwnProfile() throws Exception {
        when(service.get(organizerId)).thenReturn(new OrganizerProfileView(true, "1234567890123", null, null, null, null));

        mockMvc.perform(get("/organizer/profile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vatRegistered").value(true))
                .andExpect(jsonPath("$.data.taxId").value("1234567890123"));
    }

    @Test
    void putPassesForm() throws Exception {
        mockMvc.perform(put("/organizer/profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vatRegistered\":true,\"taxId\":\"1234567890123\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/organizer/profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vatRegistered\":false}"))
                .andExpect(status().isOk());

        verify(service).update(organizerId, new OrganizerProfileForm(true, "1234567890123", null, null, null, null));
        verify(service).update(organizerId, new OrganizerProfileForm(false, null, null, null, null, null));
    }

    @Test
    void putValidatesBody() throws Exception {
        for (String body : List.of("{}", "{\"vatRegistered\":null}",
                "{\"vatRegistered\":true,\"taxId\":\"123\"}",
                "{\"vatRegistered\":true,\"taxId\":\"12345678901ab\"}",
                "{\"vatRegistered\":true,\"taxId\":\"12345678901234\"}")) {
            mockMvc.perform(put("/organizer/profile").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }
}
