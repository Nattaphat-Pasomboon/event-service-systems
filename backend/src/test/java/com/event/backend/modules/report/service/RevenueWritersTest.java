package com.event.backend.modules.report.service;

import com.event.backend.modules.report.dto.RevenueReport;
import com.event.backend.modules.report.dto.RevenueReport.RevenueRow;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RevenueWritersTest {

    private static RevenueReport report(int rows) {
        List<RevenueRow> list = new ArrayList<>();
        BigDecimal running = BigDecimal.ZERO;
        for (int index = 0; index < rows; index++) {
            BigDecimal paid = index % 2 == 0 ? new BigDecimal("1500.00") : BigDecimal.ZERO.setScale(2);
            running = running.add(paid);
            list.add(new RevenueRow("งานตลาดนัดสินค้าท้องถิ่น ครั้งที่ " + index, "ร้านน้ำชาเก๋ไก๋ " + index,
                    index % 3 == 0 ? "โซน A" : "A" + index, new BigDecimal("1500.00"), paid,
                    new BigDecimal("1500.00").subtract(paid), running,
                    paid.signum() > 0 ? LocalDateTime.of(2026, 12, 1, 9, 30) : null,
                    paid.signum() > 0 ? "ชำระแล้ว" : "รอตรวจสลิป"));
        }
        return new RevenueReport("ผู้จัดงานตัวอย่าง", "รายเดือน 2026-12", LocalDateTime.of(2026, 12, 16, 12, 0),
                List.copyOf(list), new BigDecimal("1500.00").multiply(BigDecimal.valueOf(rows)),
                running, new BigDecimal("1500.00").multiply(BigDecimal.valueOf(rows)).subtract(running));
    }

    @Test
    void excelHasHeaderRowsAndATotalLineWithNumbersAndPlainText() throws IOException {
        byte[] file = new RevenueXlsxWriter().write(report(3));

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            Sheet sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).contains("รายเดือน 2026-12");
            assertThat(sheet.getRow(4).getCell(0).getStringCellValue()).isEqualTo("ชื่องาน");
            assertThat(sheet.getRow(4).getCell(8).getStringCellValue()).isEqualTo("สถานะการจ่าย");
            assertThat(sheet.getRow(5).getCell(2).getStringCellValue()).isEqualTo("โซน A");
            assertThat(sheet.getRow(5).getCell(3).getNumericCellValue()).isEqualTo(1500.00);
            assertThat(sheet.getRow(5).getCell(7).getStringCellValue()).isEqualTo("2026-12-01 09:30");
            assertThat(sheet.getRow(6).getCell(7).getStringCellValue()).isEmpty();
            assertThat(sheet.getRow(8).getCell(0).getStringCellValue()).isEqualTo("รวม");
            assertThat(sheet.getRow(8).getCell(3).getNumericCellValue()).isEqualTo(4500.00);
            assertThat(sheet.getRow(8).getCell(4).getNumericCellValue()).isEqualTo(3000.00);
        }
    }

    @Test
    void aVendorNameThatLooksLikeAFormulaStaysPlainText() throws IOException {
        RevenueReport formula = new RevenueReport("ผู้จัดงาน", "รายปี 2026", LocalDateTime.of(2026, 1, 1, 0, 0),
                List.of(new RevenueRow("งาน", "=HYPERLINK(\"http://x\")", "A1", BigDecimal.TEN, BigDecimal.ZERO,
                        BigDecimal.TEN, BigDecimal.ZERO, null, "รอชำระ")), BigDecimal.TEN, BigDecimal.ZERO,
                BigDecimal.TEN);

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(new RevenueXlsxWriter().write(formula)))) {
            assertThat(workbook.getSheetAt(0).getRow(5).getCell(1).getCellType().name()).isEqualTo("STRING");
        }
    }

    @Test
    void pdfIsAValidDocumentWithEmbeddedThaiFontAndManyPages() throws IOException {
        byte[] file = new RevenuePdfWriter().write(report(120));

        assertThat(new String(file, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        String raw = new String(file, StandardCharsets.ISO_8859_1);
        assertThat(raw).contains("Sarabun").contains("/FontFile2");
        assertThat(raw.split("/Type /Page\\b|/Type/Page\\b").length - 1).isGreaterThan(2);
        String out = System.getProperty("revenue.pdf.out");
        if (out != null) {
            Files.write(Path.of(out), file);
        }
    }
}
