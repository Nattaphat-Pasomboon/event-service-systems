package com.event.backend.common.config;

import com.event.backend.modules.admin.dto.EventApprovalResponse;
import com.event.backend.modules.admin.service.AccountStatusService;
import com.event.backend.modules.admin.service.EventDecisionService;
import com.event.backend.modules.auth.service.JwtService;
import com.event.backend.modules.event.dto.EventSubmissionResponse;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.service.EventSubmissionService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ยืนยันกฎสิทธิ์ใน SecurityConfig ของ endpoint /events ที่ไม่ได้อยู่ใต้ /admin */
@SpringBootTest(properties = "app.jwt.secret=test-secret-key-that-is-at-least-32-bytes")
@AutoConfigureMockMvc
class EventEndpointSecurityTest {

    private static final String APPROVE_BODY = "{\"decision\":\"APPROVE\"}";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    JwtService jwtService;
    @MockitoBean
    UserAccountRepository userAccountRepository;
    @MockitoBean
    EventDecisionService eventDecisionService;
    @MockitoBean
    EventSubmissionService eventSubmissionService;
    @MockitoBean
    AccountStatusService accountStatusService;

    private final UUID eventId = UUID.randomUUID();

    @Test
    void approvalIsAllowedOnlyForAdmin() throws Exception {
        when(eventDecisionService.decide(any(), any(), any())).thenReturn(
                new EventApprovalResponse(eventId, "EV-0021", Event.Status.OPEN, LocalDateTime.now()));

        approve(null).andExpect(status().isUnauthorized());
        approve(tokenOf(UserAccount.Role.VENDOR)).andExpect(status().isForbidden());
        approve(tokenOf(UserAccount.Role.ORGANIZER)).andExpect(status().isForbidden());
        approve(tokenOf(UserAccount.Role.ADMIN)).andExpect(status().isOk());
    }

    @Test
    void submissionIsAllowedOnlyForOrganizer() throws Exception {
        when(eventSubmissionService.submit(any(), any())).thenReturn(new EventSubmissionResponse(
                eventId, "EV-0021", Event.Status.PENDING_APPROVAL, LocalDateTime.now(), LocalDateTime.now()));

        submit(null).andExpect(status().isUnauthorized());
        submit(tokenOf(UserAccount.Role.VENDOR)).andExpect(status().isForbidden());
        submit(tokenOf(UserAccount.Role.ADMIN)).andExpect(status().isForbidden());
        submit(tokenOf(UserAccount.Role.ORGANIZER)).andExpect(status().isOk());
    }

    @Test
    void suspendAndReactivateAreAllowedOnlyForActiveAdmin() throws Exception {
        for (String path : new String[]{"/users/{id}/suspend", "/users/{id}/reactivate"}) {
            accountAction(path, null).andExpect(status().isUnauthorized());
            accountAction(path, tokenOf(UserAccount.Role.VENDOR)).andExpect(status().isForbidden());
            accountAction(path, tokenOf(UserAccount.Role.ORGANIZER)).andExpect(status().isForbidden());
            accountAction(path, tokenOf(UserAccount.Role.ADMIN)).andExpect(status().isOk());
        }
    }

    private org.springframework.test.web.servlet.ResultActions accountAction(String path, String token)
            throws Exception {
        var request = post(path, UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"TEMPORARY\",\"reason\":\"test\"}");
        return mockMvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    private org.springframework.test.web.servlet.ResultActions approve(String token) throws Exception {
        var request = patch("/events/{id}/approval", eventId).contentType(MediaType.APPLICATION_JSON)
                .content(APPROVE_BODY);
        return mockMvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    private org.springframework.test.web.servlet.ResultActions submit(String token) throws Exception {
        var request = post("/events/{id}/submit", eventId);
        return mockMvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    /** ออก token จริงให้บัญชีที่ role ตามที่ระบุ และให้ repository ที่ mock ไว้คืนบัญชีนั้นตอน filter ตรวจ */
    private String tokenOf(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setEmail(role.name().toLowerCase() + "@example.com");
        account.setDisplayName(role.name());
        account.setRole(role);
        account.setStatus(UserAccount.Status.ACTIVE);
        if (role == UserAccount.Role.ORGANIZER) {
            account.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        }
        when(userAccountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        return jwtService.issue(account);
    }
}
