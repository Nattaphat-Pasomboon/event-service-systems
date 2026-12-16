package com.event.backend.modules.report.controller;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.report.dto.RevenueReport;
import com.event.backend.modules.report.service.RevenuePdfWriter;
import com.event.backend.modules.report.service.RevenueReportService;
import com.event.backend.modules.report.service.RevenueXlsxWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ReportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final RevenueReportService reportService;
    private final RevenueXlsxWriter xlsxWriter;
    private final RevenuePdfWriter pdfWriter;

    /**
     * fmt คือ xlsx หรือ pdf period คือ day, month หรือ year (ค่าเริ่มต้น month) date คือวันใดก็ได้ในช่วง (ค่าเริ่มต้นวันนี้)
     * organizerId ใช้เฉพาะ Admin ผู้จัดงานไม่ต้องส่ง
     */
    @GetMapping("/reports/revenue")
    public ResponseEntity<byte[]> revenue(@AuthenticationPrincipal UUID userId,
                                          @RequestParam String fmt,
                                          @RequestParam(defaultValue = "month") String period,
                                          @RequestParam(required = false)
                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                          @RequestParam(required = false) UUID organizerId) {
        String format = fmt.strip().toLowerCase(Locale.ROOT);
        if (!format.equals("xlsx") && !format.equals("pdf")) {
            throw new BusinessException("fmt ต้องเป็น xlsx หรือ pdf");
        }
        RevenueReportService.Period range;
        try {
            range = RevenueReportService.Period.valueOf(period.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("period ต้องเป็น day, month หรือ year");
        }
        RevenueReport report = reportService.build(userId, organizerId, range, date);
        boolean pdf = format.equals("pdf");
        return ResponseEntity.ok()
                .contentType(pdf ? MediaType.APPLICATION_PDF : XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("revenue-" + range.name().toLowerCase(Locale.ROOT) + "." + format).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(pdf ? pdfWriter.write(report) : xlsxWriter.write(report));
    }
}
