package com.event.backend.modules.organizer.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.organizer.dto.OrganizerRequestCreated;
import com.event.backend.modules.organizer.service.OrganizerRequestStatusService;
import com.event.backend.modules.organizer.service.OrganizerRequestSubmissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrganizerRequestControllerTest {

    private final OrganizerRequestSubmissionService service = mock(OrganizerRequestSubmissionService.class);
    private final OrganizerRequestStatusService statusService = mock(OrganizerRequestStatusService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new OrganizerRequestController(service, statusService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID userId = UUID.randomUUID();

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
    void statusIsReadOnlyForTheSignedInUser() throws Exception {
        mockMvc.perform(get("/organizer-requests/me").param("userId", UUID.randomUUID().toString()))
                .andExpect(status().isOk());

        verify(statusService).latestOf(userId);
    }

    @Test
    void submitReturnsTheNewRequest() throws Exception {
        when(service.submit(eq(userId), any())).thenReturn(new OrganizerRequestCreated(UUID.randomUUID(), "ORG-0012",
                OrganizerRequest.Status.PENDING, LocalDateTime.of(2026, 12, 8, 9, 0),
                LocalDateTime.of(2026, 12, 11, 9, 0)));

        mockMvc.perform(post("/organizer-requests").contentType(MediaType.APPLICATION_JSON).content("""
                        {"contactName":"สมชาย","contactEmail":"somchai@example.com","contactPhone":"081-234-5678",
                         "businessName":"ตลาด","businessType":"อีเวนต์","businessAddress":"กรุงเทพ","idCardKey":"k"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("ORG-0012"))
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    void submitRejectsPhoneWithoutEnoughDigit() throws Exception {
        mockMvc.perform(post("/organizer-requests").contentType(MediaType.APPLICATION_JSON).content("""
                        {"contactName":"สมชาย","contactEmail":"somchai@example.com","contactPhone":"(--) 12345678",
                         "businessName":"ตลาด","businessType":"อีเวนต์","businessAddress":"กรุงเทพ","idCardKey":"k"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("contactPhone")));
        verifyNoInteractions(service);
    }

    @Test
    void submitReportsEveryInvalidField() throws Exception {
        mockMvc.perform(post("/organizer-requests").contentType(MediaType.APPLICATION_JSON).content("""
                        {"contactName":" ","contactEmail":"not-mail","contactPhone":"abc",
                         "businessPhotoKeyList":["1","2","3","4","5","6"]}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("contactName")))
                .andExpect(jsonPath("$.message").value(containsString("contactEmail")))
                .andExpect(jsonPath("$.message").value(containsString("contactPhone")))
                .andExpect(jsonPath("$.message").value(containsString("businessName")))
                .andExpect(jsonPath("$.message").value(containsString("businessType")))
                .andExpect(jsonPath("$.message").value(containsString("businessAddress")))
                .andExpect(jsonPath("$.message").value(containsString("idCardKey")))
                .andExpect(jsonPath("$.message").value(containsString("businessPhotoKeyList")));
        verifyNoInteractions(service);
    }
}
