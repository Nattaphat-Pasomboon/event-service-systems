package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.service.AdminAppealService;
import com.event.backend.modules.admin.service.AppealAttachmentDownloadService;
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
    private final AppealAttachmentDownloadService downloadService = mock(AppealAttachmentDownloadService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AppealController(adminAppealService, appealDecisionService,
                    mock(AppealAttachmentUrlService.class), downloadService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void listDefaultsToPending() throws Exception {
        mockMvc.perform(get("/appeals")).andExpect(status().isOk());

        verify(adminAppealService).list("pending", 0, 20);
    }

    @Test
    void attachmentIsServedInlineAndNeverCached() throws Exception {
        UUID appealId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        org.mockito.Mockito.when(downloadService.download(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(appealId),
                org.mockito.ArgumentMatchers.eq(attachmentId)))
                .thenReturn(new AppealAttachmentDownloadService.AttachmentFile("AP-0001-x.pdf", "application/pdf",
                        new byte[]{1, 2}));

        mockMvc.perform(get("/appeals/{id}/attachments/{attachmentId}", appealId, attachmentId))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .contentType("application/pdf"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"));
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
