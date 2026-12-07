package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.EventApprovalPage;
import com.event.backend.modules.admin.service.AdminEventService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminEventControllerTest {

    private final AdminEventService adminEventService = mock(AdminEventService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AdminEventController(adminEventService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void listDefaultsToFirstPageOfPending() throws Exception {
        when(adminEventService.list("pending", 0, 20)).thenReturn(new EventApprovalPage(List.of(), 0, 20, 5, 1));

        mockMvc.perform(get("/admin/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElement").value(5));
    }

    @Test
    void listRejectsPageThatIsNotNumber() throws Exception {
        mockMvc.perform(get("/admin/events").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("ค่าของพารามิเตอร์ page ไม่ถูกต้อง"));
        verifyNoInteractions(adminEventService);
    }

    @Test
    void detailReturnsNotFoundForUnknownEvent() throws Exception {
        UUID id = UUID.randomUUID();
        when(adminEventService.detail(id)).thenThrow(new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event"));

        mockMvc.perform(get("/admin/events/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("ไม่พบ Event"));
    }

    @Test
    void detailRejectsIdThatIsNotUuid() throws Exception {
        mockMvc.perform(get("/admin/events/abc"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(adminEventService);
    }
}
