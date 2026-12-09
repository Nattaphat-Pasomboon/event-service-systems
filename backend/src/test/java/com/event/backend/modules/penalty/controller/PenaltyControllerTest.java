package com.event.backend.modules.penalty.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.penalty.dto.BookingAppealDecision;
import com.event.backend.modules.penalty.dto.BookingAppealForm;
import com.event.backend.modules.penalty.dto.BookingAppealPage;
import com.event.backend.modules.penalty.dto.BookingAppealView;
import com.event.backend.modules.penalty.dto.BookingRight;
import com.event.backend.modules.penalty.entity.BookingAppeal;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.service.BookingAppealService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PenaltyControllerTest {

    private final BookingAppealService service = mock(BookingAppealService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new BookingRightController(service), new AdminBookingAppealController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userId, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void vendorReadsOwnBookingRight() throws Exception {
        when(service.myRight(userId)).thenReturn(
                new BookingRight(false, VendorPenalty.Status.APPEAL_REQUIRED, 2, null, "ต้องอุทธรณ์", null));

        mockMvc.perform(get("/vendor/booking-right"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canBook").value(false))
                .andExpect(jsonPath("$.data.status").value("APPEAL_REQUIRED"))
                .andExpect(jsonPath("$.data.noShowCount").value(2));
    }

    @Test
    void vendorSubmitsAppeal() throws Exception {
        when(service.submit(eq(userId), any(BookingAppealForm.class))).thenReturn(view());

        mockMvc.perform(post("/vendor/booking-appeals").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"ขอสิทธิ์คืน\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"));

        verify(service).submit(userId, new BookingAppealForm("ขอสิทธิ์คืน"));
    }

    @Test
    void appealNeedsAMessageNoLongerThan2000() throws Exception {
        for (String body : new String[]{"{}", "{\"message\":\"\"}", "{\"message\":\"   \"}",
                "{\"message\":\"" + "ก".repeat(2001) + "\"}"}) {
            mockMvc.perform(post("/vendor/booking-appeals").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void adminListsAppealsWithPagingAndStatusFilter() throws Exception {
        when(service.list(BookingAppeal.Status.REJECTED, 1, 5)).thenReturn(new BookingAppealPage(List.of(view()), 1, 5, 6, 2));

        mockMvc.perform(get("/admin/booking-appeals").param("status", "REJECTED").param("page", "1")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElement").value(6))
                .andExpect(jsonPath("$.data.itemList.length()").value(1));
        mockMvc.perform(get("/admin/booking-appeals").param("status", "BOGUS")).andExpect(status().isBadRequest());
    }

    @Test
    void adminListDefaultsToFirstPageOfTwenty() throws Exception {
        when(service.list(null, 0, 20)).thenReturn(new BookingAppealPage(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/admin/booking-appeals")).andExpect(status().isOk());

        verify(service).list(null, 0, 20);
    }

    @Test
    void adminDecidesAppealWithReason() throws Exception {
        UUID appealId = UUID.randomUUID();
        when(service.decide(eq(userId), eq(appealId), any(BookingAppealDecision.class))).thenReturn(view());

        mockMvc.perform(patch("/admin/booking-appeals/{id}", appealId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"ACCEPT\",\"reason\":\"หลักฐานครบ\"}"))
                .andExpect(status().isOk());

        verify(service).decide(userId, appealId,
                new BookingAppealDecision(BookingAppealDecision.Decision.ACCEPT, "หลักฐานครบ"));
    }

    @Test
    void decisionNeedsKnownValueAndReason() throws Exception {
        UUID appealId = UUID.randomUUID();
        for (String body : new String[]{"{}", "{\"decision\":\"ACCEPT\"}", "{\"decision\":\"ACCEPT\",\"reason\":\" \"}",
                "{\"decision\":\"MAYBE\",\"reason\":\"x\"}", "{\"reason\":\"x\"}"}) {
            mockMvc.perform(patch("/admin/booking-appeals/{id}", appealId).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    private BookingAppealView view() {
        return new BookingAppealView(UUID.randomUUID(), userId, "ผู้ค้า", "ขอสิทธิ์คืน",
                BookingAppeal.Status.PENDING, null, null, java.time.LocalDateTime.now());
    }
}
