package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.service.AccountStatusService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountStatusControllerTest {

    private final AccountStatusService accountStatusService = mock(AccountStatusService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AccountStatusController(accountStatusService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void suspendRequiresTypeAndReason() throws Exception {
        for (String body : new String[]{
                "{}",
                "{\"reason\":\"x\"}",
                "{\"type\":\"TEMPORARY\"}",
                "{\"type\":\"TEMPORARY\",\"reason\":\"   \"}",
                "{\"type\":\"FOREVER\",\"reason\":\"x\"}",
                "{\"type\":\"TEMPORARY\",\"reason\":\"" + "x".repeat(2001) + "\"}"}) {
            mockMvc.perform(post("/users/{id}/suspend", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(accountStatusService);
    }
}
