package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.dto.OrganizerRequestPage;
import com.event.backend.modules.admin.service.AdminOrganizerRequestService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminOrganizerRequestControllerTest {

    private final AdminOrganizerRequestService adminOrganizerRequestService = mock(AdminOrganizerRequestService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AdminOrganizerRequestController(adminOrganizerRequestService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void listDefaultsToFirstPageOfPending() throws Exception {
        when(adminOrganizerRequestService.list("pending", 0, 20))
                .thenReturn(new OrganizerRequestPage(List.of(), 0, 20, 7, 1));

        mockMvc.perform(get("/admin/organizer-requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElement").value(7));
    }

    @Test
    void listRejectsPageThatIsNotNumber() throws Exception {
        mockMvc.perform(get("/admin/organizer-requests").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("ค่าของพารามิเตอร์ page ไม่ถูกต้อง"));
        verifyNoInteractions(adminOrganizerRequestService);
    }
}
