package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.service.AdminDisputeService;
import com.event.backend.modules.admin.service.DisputeEvidenceUrlService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminDisputeControllerTest {

    private final AdminDisputeService service = mock(AdminDisputeService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AdminDisputeController(service, mock(DisputeEvidenceUrlService.class)))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void rejectsUnknownStatusAndTooLongText() throws Exception {
        for (String body : new String[]{
                "{\"status\":\"CLOSED\",\"reason\":\"x\"}",
                "{\"note\":\"" + "x".repeat(2001) + "\"}",
                "{\"status\":\"RESOLVED\",\"reason\":\"" + "x".repeat(2001) + "\"}"}) {
            mockMvc.perform(patch("/admin/disputes/{id}", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }
}
