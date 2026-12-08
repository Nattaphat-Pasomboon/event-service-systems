package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.service.AdminAppealService;
import com.event.backend.modules.admin.service.AppealAttachmentUrlService;
import com.event.backend.modules.admin.service.AppealDecisionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AppealControllerTest {

    private final AdminAppealService adminAppealService = mock(AdminAppealService.class);
    private final AppealDecisionService appealDecisionService = mock(AppealDecisionService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AppealController(adminAppealService, appealDecisionService,
                    mock(AppealAttachmentUrlService.class)))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void listDefaultsToPending() throws Exception {
        mockMvc.perform(get("/appeals")).andExpect(status().isOk());

        verify(adminAppealService).list("pending", 0, 20);
    }

    @Test
    void decisionRequiresDecisionAndMessage() throws Exception {
        for (String body : new String[]{
                "{}",
                "{\"reason\":\"x\"}",
                "{\"decision\":\"ACCEPT\"}",
                "{\"decision\":\"REJECT\",\"reason\":\"   \"}",
                "{\"decision\":\"MAYBE\",\"reason\":\"x\"}",
                "{\"decision\":\"ACCEPT\",\"reason\":\"" + "x".repeat(2001) + "\"}"}) {
            mockMvc.perform(patch("/appeals/{id}", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(appealDecisionService);
    }
}
