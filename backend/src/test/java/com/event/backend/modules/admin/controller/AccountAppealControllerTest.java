package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.service.AppealSubmissionService;
import com.event.backend.modules.admin.service.MyAppealService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountAppealControllerTest {

    private final AppealSubmissionService submissionService = mock(AppealSubmissionService.class);
    private final MyAppealService myAppealService = mock(MyAppealService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AccountAppealController(submissionService, myAppealService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void forwardsReasonAndEvidenceFiles() throws Exception {
        mockMvc.perform(multipart("/appeals")
                        .file(new MockMultipartFile("files", "a.png", "image/png", new byte[]{1}))
                        .file(new MockMultipartFile("files", "b.pdf", "application/pdf", new byte[]{2}))
                        .param("reason", "ขออุทธรณ์"))
                .andExpect(status().isOk());

        verify(submissionService).submit(any(), eq("ขออุทธรณ์"), any());
    }

    @Test
    void evidenceIsOptionalButReasonIsRequired() throws Exception {
        mockMvc.perform(multipart("/appeals").param("reason", "ขออุทธรณ์")).andExpect(status().isOk());
        mockMvc.perform(multipart("/appeals")).andExpect(status().isBadRequest());

        verify(submissionService).submit(any(), eq("ขออุทธรณ์"), eq(null));
    }

    @Test
    void listsOwnAppeals() throws Exception {
        mockMvc.perform(get("/me/appeals")).andExpect(status().isOk());

        verify(myAppealService).list(any());
        verifyNoInteractions(submissionService);
    }
}
