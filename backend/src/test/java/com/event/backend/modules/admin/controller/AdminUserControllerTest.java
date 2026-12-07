package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.dto.UserPage;
import com.event.backend.modules.admin.service.AdminUserService;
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

class AdminUserControllerTest {

    private final AdminUserService adminUserService = mock(AdminUserService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AdminUserController(adminUserService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void listPassesFiltersAndDefaultsPaging() throws Exception {
        when(adminUserService.list("สมชาย", "VENDOR", "ACTIVE", "PENDING", 0, 20))
                .thenReturn(new UserPage(List.of(), 0, 20, 3, 1));

        mockMvc.perform(get("/admin/users").param("q", "สมชาย").param("role", "VENDOR").param("status", "ACTIVE")
                        .param("organizerStatus", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElement").value(3));
    }

    @Test
    void listRejectsPageThatIsNotNumber() throws Exception {
        mockMvc.perform(get("/admin/users").param("page", "abc"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(adminUserService);
    }

    @Test
    void historyReturnsNotFoundForUnknownUser() throws Exception {
        UUID id = UUID.randomUUID();
        when(adminUserService.history(id)).thenThrow(new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));

        mockMvc.perform(get("/admin/users/{id}/history", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("ไม่พบบัญชีผู้ใช้"));
    }

    @Test
    void historyRejectsIdThatIsNotUuid() throws Exception {
        mockMvc.perform(get("/admin/users/abc/history")).andExpect(status().isBadRequest());
        verifyNoInteractions(adminUserService);
    }
}
