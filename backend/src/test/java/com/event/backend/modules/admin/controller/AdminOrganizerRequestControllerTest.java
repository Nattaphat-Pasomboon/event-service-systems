package com.event.backend.modules.admin.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.admin.dto.OrganizerChecklist;
import com.event.backend.modules.admin.dto.OrganizerDecisionRequest;
import com.event.backend.modules.admin.dto.OrganizerDecisionResponse;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.dto.OrganizerRequestPage;
import com.event.backend.modules.admin.service.AdminOrganizerRequestService;
import com.event.backend.modules.admin.service.OrganizerDecisionService;
import com.event.backend.modules.admin.service.OrganizerDocumentDownloadService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminOrganizerRequestControllerTest {

    private final AdminOrganizerRequestService adminOrganizerRequestService = mock(AdminOrganizerRequestService.class);
    private final OrganizerDocumentDownloadService organizerDocumentDownloadService = mock(OrganizerDocumentDownloadService.class);
    private final OrganizerDecisionService organizerDecisionService = mock(OrganizerDecisionService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AdminOrganizerRequestController(adminOrganizerRequestService,
                    organizerDocumentDownloadService, organizerDecisionService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID id = UUID.randomUUID();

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

    @Test
    void detailRejectsIdThatIsNotUuid() throws Exception {
        mockMvc.perform(get("/admin/organizer-requests/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("ค่าของพารามิเตอร์ id ไม่ถูกต้อง"));
        verifyNoInteractions(adminOrganizerRequestService);
    }

    @Test
    void updateChecklistPassesAllFourFieldsToService() throws Exception {
        mockMvc.perform(put("/admin/organizer-requests/{id}/checklist", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dataComplete":true,"documentValid":false,"nameMatched":true,"historyTrusted":false}
                                """))
                .andExpect(status().isOk());

        verify(adminOrganizerRequestService).updateChecklist(any(), eq(id),
                eq(new OrganizerChecklist(true, false, true, false)));
    }

    @Test
    void updateChecklistRejectsMissingField() throws Exception {
        mockMvc.perform(put("/admin/organizer-requests/{id}/checklist", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataComplete\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("documentValid")));
        verifyNoInteractions(adminOrganizerRequestService);
    }

    @Test
    void documentStreamsTheFileWithoutCaching() throws Exception {
        UUID documentId = UUID.randomUUID();
        when(organizerDocumentDownloadService.download(any(), eq(id), eq(documentId)))
                .thenReturn(new OrganizerDocumentDownloadService.DocumentFile("ORG-0012-ID_CARD.pdf",
                        "application/pdf", new byte[]{1, 2, 3}));

        mockMvc.perform(get("/admin/organizer-requests/{id}/documents/{documentId}", id, documentId))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", containsString("ORG-0012-ID_CARD.pdf")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(new byte[]{1, 2, 3}));
    }

    @Test
    void decidePassesDecisionAndReasonToService() throws Exception {
        when(organizerDecisionService.decide(any(), eq(id), any())).thenReturn(
                new OrganizerDecisionResponse(id, "ORG-0012", OrganizerRequest.Status.REJECTED,
                        LocalDateTime.of(2026, 12, 6, 10, 0)));

        mockMvc.perform(patch("/admin/organizer-requests/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision":"REJECT","rejectTopic":"เอกสารไม่ครบ","rejectDetail":"ขาดสำเนาบัตร"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        verify(organizerDecisionService).decide(any(), eq(id),
                eq(new OrganizerDecisionRequest(OrganizerDecisionRequest.Decision.REJECT, "เอกสารไม่ครบ",
                        "ขาดสำเนาบัตร")));
    }

    @Test
    void decideRejectsMissingOrUnknownDecision() throws Exception {
        mockMvc.perform(patch("/admin/organizer-requests/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("decision")));
        mockMvc.perform(patch("/admin/organizer-requests/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"MAYBE\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(organizerDecisionService);
    }
}
