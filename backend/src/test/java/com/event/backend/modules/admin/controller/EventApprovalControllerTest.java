package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.dto.EventApprovalRequest;
import com.event.backend.modules.admin.dto.EventApprovalResponse;
import com.event.backend.modules.admin.service.EventDecisionService;
import com.event.backend.modules.event.entity.Event;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EventApprovalControllerTest {

    private final EventDecisionService eventDecisionService = mock(EventDecisionService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new EventApprovalController(eventDecisionService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID id = UUID.randomUUID();

    @Test
    void decidePassesDecisionToService() throws Exception {
        when(eventDecisionService.decide(any(), eq(id), any())).thenReturn(
                new EventApprovalResponse(id, "EV-0021", Event.Status.DRAFT, LocalDateTime.of(2026, 12, 7, 10, 0)));

        mockMvc.perform(patch("/events/{id}/approval", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision":"REJECT","fixSection":"ผังบูธ","reason":"ผังยังไม่ครบ"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"));

        verify(eventDecisionService).decide(any(), eq(id),
                eq(new EventApprovalRequest(EventApprovalRequest.Decision.REJECT, "ผังบูธ", "ผังยังไม่ครบ")));
    }

    @Test
    void decideRejectsMissingOrUnknownDecision() throws Exception {
        mockMvc.perform(patch("/events/{id}/approval", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("decision")));
        mockMvc.perform(patch("/events/{id}/approval", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"MAYBE\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(eventDecisionService);
    }
}
