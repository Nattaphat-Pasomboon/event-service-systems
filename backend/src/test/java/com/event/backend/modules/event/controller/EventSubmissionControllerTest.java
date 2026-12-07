package com.event.backend.modules.event.controller;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.event.service.EventSubmissionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EventSubmissionControllerTest {

    private final EventSubmissionService eventSubmissionService = mock(EventSubmissionService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new EventSubmissionController(eventSubmissionService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    @Test
    void submitReturnsNotFoundFromService() throws Exception {
        UUID id = UUID.randomUUID();
        when(eventSubmissionService.submit(any(), eq(id)))
                .thenThrow(new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event"));

        mockMvc.perform(post("/events/{id}/submissions", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("ไม่พบ Event"));
    }

    @Test
    void submitRejectsIdThatIsNotUuid() throws Exception {
        mockMvc.perform(post("/events/abc/submissions")).andExpect(status().isBadRequest());
    }
}
