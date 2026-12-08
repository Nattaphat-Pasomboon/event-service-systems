package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.service.AdminAuditLogService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminAuditLogControllerTest {

    private final AdminAuditLogService service = mock(AdminAuditLogService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AdminAuditLogController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void passesParameterWithDefaultPage() throws Exception {
        mockMvc.perform(get("/admin/audit-logs").param("actor", "a").param("action", "EVENT_APPROVE")
                        .param("from", "2026-12-01").param("to", "2026-12-02"))
                .andExpect(status().isOk());

        verify(service).list("a", "EVENT_APPROVE", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2), 0, 20);
    }

    @Test
    void rejectsBadDate() throws Exception {
        mockMvc.perform(get("/admin/audit-logs").param("from", "01/12/2026"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void offersNoWayToChangeOrDelete() throws Exception {
        for (var request : java.util.List.of(post("/admin/audit-logs"), put("/admin/audit-logs"),
                patch("/admin/audit-logs"), delete("/admin/audit-logs"))) {
            mockMvc.perform(request).andExpect(status().isMethodNotAllowed());
        }
        verifyNoInteractions(service);
    }
}
