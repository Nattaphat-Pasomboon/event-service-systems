package com.event.backend.modules.report.service;

import com.event.backend.modules.report.dto.RevenueReport;
import com.event.backend.modules.report.dto.RevenueReport.RevenueRow;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.DecimalFormat;

/**
 * เขียนรายงานรายได้เป็น PDF ฝังฟอนต์ Sarabun (SIL OFL) จาก resources ทุกครั้ง ไม่พึ่งฟอนต์ในเครื่องเซิร์ฟเวอร์
 * ตารางตัดหน้าได้และซ้ำหัวตารางทุกหน้า มีเลขหน้าท้ายกระดาษ
 */
@Component
public class RevenuePdfWriter {

    private static final float[] WIDTH = {22, 19, 10, 9, 9, 9, 11, 13, 10};

    private final byte[] regular = load("fonts/Sarabun-Regular.ttf");
    private final byte[] bold = load("fonts/Sarabun-Bold.ttf");

    public byte[] write(RevenueReport report) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 28, 28, 28, 40);
            PdfWriter writer = PdfWriter.getInstance(document, out);
            BaseFont regularBase = font(regular, "Sarabun-Regular.ttf");
            BaseFont boldBase = font(bold, "Sarabun-Bold.ttf");
            writer.setPageEvent(new PageNumber(regularBase));
            document.open();

            Font title = new Font(boldBase, 18);
            Font normal = new Font(regularBase, 11);
            Font head = new Font(boldBase, 10, Font.NORMAL, Color.WHITE);
            Font cell = new Font(regularBase, 10);
            Font cellBold = new Font(boldBase, 10);

            document.add(new Paragraph("รายงานรายได้ " + report.periodLabel(), title));
            document.add(new Paragraph("ผู้จัดงาน: " + report.organizerName(), normal));
            document.add(new Paragraph("ออกรายงานเมื่อ " + report.generatedAt().format(RevenueXlsxWriter.DATE_TIME),
                    normal));
            document.add(new Paragraph(" ", normal));

            PdfPTable table = new PdfPTable(WIDTH);
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            for (String name : RevenueXlsxWriter.HEADER) {
                PdfPCell header = new PdfPCell(new Phrase(name, head));
                header.setBackgroundColor(new Color(0x33, 0x4E, 0x68));
                header.setPadding(4);
                header.setHorizontalAlignment(Element.ALIGN_CENTER);
                table.addCell(header);
            }
            DecimalFormat money = new DecimalFormat("#,##0.00");
            for (RevenueRow row : report.rows()) {
                text(table, row.eventName(), cell, Element.ALIGN_LEFT);
                text(table, row.vendorName(), cell, Element.ALIGN_LEFT);
                text(table, row.space(), cell, Element.ALIGN_LEFT);
                text(table, money.format(row.rent()), cell, Element.ALIGN_RIGHT);
                text(table, money.format(row.paid()), cell, Element.ALIGN_RIGHT);
                text(table, money.format(row.outstanding()), cell, Element.ALIGN_RIGHT);
                text(table, money.format(row.cumulativePaid()), cell, Element.ALIGN_RIGHT);
                text(table, row.paidAt() == null ? "-" : row.paidAt().format(RevenueXlsxWriter.DATE_TIME), cell,
                        Element.ALIGN_LEFT);
                text(table, row.status(), cell, Element.ALIGN_LEFT);
            }
            text(table, "รวม", cellBold, Element.ALIGN_LEFT);
            text(table, "", cellBold, Element.ALIGN_LEFT);
            text(table, "", cellBold, Element.ALIGN_LEFT);
            text(table, money.format(report.totalRent()), cellBold, Element.ALIGN_RIGHT);
            text(table, money.format(report.totalPaid()), cellBold, Element.ALIGN_RIGHT);
            text(table, money.format(report.totalOutstanding()), cellBold, Element.ALIGN_RIGHT);
            text(table, "", cellBold, Element.ALIGN_LEFT);
            text(table, "", cellBold, Element.ALIGN_LEFT);
            text(table, "", cellBold, Element.ALIGN_LEFT);
            document.add(table);
            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException failure) {
            throw new IllegalStateException("สร้าง PDF ไม่สำเร็จ", failure);
        }
    }

    private static void text(PdfPTable table, String value, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, font));
        cell.setPadding(3);
        cell.setHorizontalAlignment(align);
        table.addCell(cell);
    }

    /** BaseFont.EMBEDDED ฝังไฟล์ฟอนต์ลงใน PDF IDENTITY_H ให้ใช้อักษรไทยได้ทุกตัว */
    private static BaseFont font(byte[] bytes, String name) throws DocumentException, IOException {
        return BaseFont.createFont(name, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, bytes, null);
    }

    private static byte[] load(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException failure) {
            throw new UncheckedIOException("ไม่พบฟอนต์ " + path, failure);
        }
    }

    private static final class PageNumber extends PdfPageEventHelper {
        private final BaseFont font;

        private PageNumber(BaseFont font) {
            this.font = font;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte canvas = writer.getDirectContent();
            ColumnText.showTextAligned(canvas, Element.ALIGN_CENTER,
                    new Phrase("หน้า " + writer.getPageNumber(), new Font(font, 9)),
                    (document.right() + document.left()) / 2, document.bottom() - 18, 0);
        }
    }
}
