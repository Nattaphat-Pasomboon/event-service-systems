package com.event.backend.modules.report.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.report.dto.RevenueReport;
import com.event.backend.modules.report.service.RevenuePdfWriter;
import com.event.backend.modules.report.service.RevenueReportService;
import com.event.backend.modules.report.service.RevenueXlsxWriter;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReportControllerTest {

    private final RevenueReportService service = mock(RevenueReportService.class);
    private final UUID userId = UUID.randomUUID();
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new ReportController(service, new RevenueXlsxWriter(), new RevenuePdfWriter()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new org.springframework.security.web.method.annotation
                    .AuthenticationPrincipalArgumentResolver())
            .build();

    private void signedIn() {
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userId, null, List.of()));
    }

    private static RevenueReport empty() {
        return new RevenueReport("ผู้จัดงาน", "รายเดือน 2026-12", LocalDateTime.of(2026, 12, 16, 12, 0), List.of(),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    @Test
    void xlsxAndPdfAreReturnedAsDownloadsWithTheRightTypeAndNoCaching() throws Exception {
        signedIn();
        when(service.build(eq(userId), any(), any(), any())).thenReturn(empty());

        mockMvc.perform(get("/reports/revenue").param("fmt", "xlsx"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("revenue-month.xlsx")))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mockMvc.perform(get("/reports/revenue").param("fmt", "PDF").param("period", "year"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("revenue-year.pdf")));
    }

    @Test
    void periodDateAndOrganizerAreHandedToTheService() throws Exception {
        signedIn();
        UUID organizer = UUID.randomUUID();
        when(service.build(any(), any(), any(), any())).thenReturn(empty());

        mockMvc.perform(get("/reports/revenue").param("fmt", "xlsx").param("period", "day")
                .param("date", "2026-12-10").param("organizerId", organizer.toString())).andExpect(status().isOk());

        verify(service).build(userId, organizer, RevenueReportService.Period.DAY, LocalDate.of(2026, 12, 10));
    }

    @Test
    void anUnknownFormatOrPeriodIsRejected() throws Exception {
        signedIn();
        mockMvc.perform(get("/reports/revenue").param("fmt", "csv")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("fmt ต้องเป็น xlsx หรือ pdf"));
        mockMvc.perform(get("/reports/revenue")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/reports/revenue").param("fmt", "pdf").param("period", "week"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("period ต้องเป็น day, month หรือ year"));
    }
}
