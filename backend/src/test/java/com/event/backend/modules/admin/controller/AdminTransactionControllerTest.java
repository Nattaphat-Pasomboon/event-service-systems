package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.service.AdminTransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminTransactionControllerTest {

    private final AdminTransactionService service = mock(AdminTransactionService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AdminTransactionController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void bindsFilterAndIsoDate() throws Exception {
        mockMvc.perform(get("/admin/transactions?status=open&from=2026-12-01&to=2026-12-07"))
                .andExpect(status().isOk());

        verify(service).list("open", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7), 0, 20);
    }

    @Test
    void refundDefaultsToOverdue() throws Exception {
        mockMvc.perform(get("/admin/refunds")).andExpect(status().isOk());

        verify(service).overdueRefund(true, 0, 20);
    }

    @Test
    void malformedValueIsBadRequest() throws Exception {
        for (String url : new String[]{"/admin/transactions?from=08/12/2026", "/admin/transactions?to=2026-13-01",
                "/admin/refunds?overdue=maybe"}) {
            mockMvc.perform(get(url)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }
}
