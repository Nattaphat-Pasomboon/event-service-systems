package com.event.backend.modules.report.service;

import com.event.backend.modules.report.dto.RevenueReport;
import com.event.backend.modules.report.dto.RevenueReport.RevenueRow;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;

/** เขียนรายงานรายได้เป็น .xlsx ข้อความทุกช่องเป็นข้อความล้วน ไม่ถูกตีความเป็นสูตร */
@Component
public class RevenueXlsxWriter {

    static final String[] HEADER = {"ชื่องาน", "ชื่อผู้ค้า", "เลขบูธ/โซน", "ค่าเช่า", "ยอดจ่ายแล้ว", "ยอดค้าง",
            "รายได้รวม (สะสม)", "วัน-เวลาที่จ่าย", "สถานะการจ่าย"};
    private static final int[] WIDTH = {32, 28, 16, 14, 14, 14, 18, 20, 18};
    static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public byte[] write(RevenueReport report) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("รายงานรายได้");
            CellStyle bold = style(workbook, true, null);
            CellStyle money = style(workbook, false, "#,##0.00");
            CellStyle boldMoney = style(workbook, true, "#,##0.00");

            sheet.createRow(0).createCell(0).setCellValue("รายงานรายได้ " + report.periodLabel());
            sheet.getRow(0).getCell(0).setCellStyle(bold);
            sheet.createRow(1).createCell(0).setCellValue("ผู้จัดงาน: " + report.organizerName());
            sheet.createRow(2).createCell(0).setCellValue("ออกรายงานเมื่อ " + report.generatedAt().format(DATE_TIME));

            Row header = sheet.createRow(4);
            for (int column = 0; column < HEADER.length; column++) {
                Cell cell = header.createCell(column);
                cell.setCellValue(HEADER[column]);
                cell.setCellStyle(bold);
                sheet.setColumnWidth(column, WIDTH[column] * 256);
            }
            int index = 5;
            for (RevenueRow data : report.rows()) {
                Row row = sheet.createRow(index++);
                row.createCell(0).setCellValue(data.eventName());
                row.createCell(1).setCellValue(data.vendorName());
                row.createCell(2).setCellValue(data.space());
                number(row, 3, data.rent(), money);
                number(row, 4, data.paid(), money);
                number(row, 5, data.outstanding(), money);
                number(row, 6, data.cumulativePaid(), money);
                row.createCell(7).setCellValue(data.paidAt() == null ? "" : data.paidAt().format(DATE_TIME));
                row.createCell(8).setCellValue(data.status());
            }
            Row total = sheet.createRow(index);
            Cell label = total.createCell(0);
            label.setCellValue("รวม");
            label.setCellStyle(bold);
            number(total, 3, report.totalRent(), boldMoney);
            number(total, 4, report.totalPaid(), boldMoney);
            number(total, 5, report.totalOutstanding(), boldMoney);
            sheet.createFreezePane(0, 5);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void number(Row row, int column, java.math.BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value.doubleValue());
        cell.setCellStyle(style);
    }

    private static CellStyle style(Workbook workbook, boolean bold, String format) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(bold);
        style.setFont(font);
        if (format != null) {
            style.setDataFormat(workbook.createDataFormat().getFormat(format));
        }
        return style;
    }
}
