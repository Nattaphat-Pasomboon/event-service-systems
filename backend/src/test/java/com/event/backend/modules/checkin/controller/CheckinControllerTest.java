package com.event.backend.modules.checkin.controller;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.checkin.dto.Attendance;
import com.event.backend.modules.checkin.dto.CheckinRequest;
import com.event.backend.modules.checkin.dto.CheckinResult;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.checkin.dto.AttendanceItem;
import com.event.backend.modules.checkin.service.AttendanceService;
import com.event.backend.modules.checkin.service.CheckinService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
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

class CheckinControllerTest {

    private final CheckinService service = mock(CheckinService.class);
    private final AttendanceService attendanceService = mock(AttendanceService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new CheckinController(service, attendanceService, com.event.backend.modules.takeover.TakeoverStub.passThrough()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID organizerId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(organizerId, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void checkInPassesOrganizerEventAndToken() throws Exception {
        when(service.checkIn(eq(organizerId), eq(eventId), any())).thenReturn(new CheckinResult(null, 3, 10));

        mockMvc.perform(post("/events/{id}/checkin", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"abc\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkedIn").value(3))
                .andExpect(jsonPath("$.data.total").value(10));

        verify(service).checkIn(organizerId, eventId, new CheckinRequest("abc", null));
    }

    @Test
    void checkInAcceptsBookingIdForTickingName() throws Exception {
        UUID bookingId = UUID.randomUUID();
        when(service.checkIn(eq(organizerId), eq(eventId), any())).thenReturn(new CheckinResult(null, 1, 1));

        mockMvc.perform(post("/events/{id}/checkin", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"" + bookingId + "\"}"))
                .andExpect(status().isOk());

        verify(service).checkIn(organizerId, eventId, new CheckinRequest(null, bookingId));
    }

    @Test
    void badBodyIsRejectedBeforeReachingService() throws Exception {
        mockMvc.perform(post("/events/{id}/checkin", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + "x".repeat(101) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/events/{id}/checkin", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":\"not-a-uuid\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/events/{id}/checkin", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("not json"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/events/not-a-uuid/checkin").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"abc\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void serviceErrorKeepsItsStatus() throws Exception {
        when(service.checkIn(any(), any(), any()))
                .thenThrow(new BusinessException(HttpStatus.CONFLICT, "การจองนี้เช็คอินแล้ว"));

        mockMvc.perform(post("/events/{id}/checkin", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"abc\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void attendanceReturnsCounts() throws Exception {
        when(service.attendance(organizerId, eventId)).thenReturn(new Attendance(2, 1, 5, List.of()));

        mockMvc.perform(get("/events/{id}/attendance", eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkedIn").value(2))
                .andExpect(jsonPath("$.data.noShow").value(1))
                .andExpect(jsonPath("$.data.total").value(5))
                .andExpect(jsonPath("$.data.itemList").isEmpty());
    }

    @Test
    void markPassesOrganizerEventBookingAndStatus() throws Exception {
        UUID bookingId = UUID.randomUUID();
        when(attendanceService.mark(organizerId, eventId, bookingId, Booking.Attendance.NO_SHOW))
                .thenReturn(new AttendanceItem(bookingId, "ผู้ค้า", "A", "A01", "อาหาร", false, null,
                        Booking.Attendance.NO_SHOW));

        mockMvc.perform(patch("/events/{id}/attendance/{bookingId}", eventId, bookingId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"NO_SHOW\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NO_SHOW"));

        verify(attendanceService).mark(organizerId, eventId, bookingId, Booking.Attendance.NO_SHOW);
    }

    @Test
    void markRejectsMissingOrUnknownStatus() throws Exception {
        UUID bookingId = UUID.randomUUID();
        for (String body : new String[]{"{}", "{\"status\":\"LATE\"}", "{\"status\":null}"}) {
            mockMvc.perform(patch("/events/{id}/attendance/{bookingId}", eventId, bookingId)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(patch("/events/{id}/attendance/not-a-uuid", eventId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"EXCUSED\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(attendanceService);
    }
}
