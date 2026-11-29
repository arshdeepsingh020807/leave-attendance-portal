package com.leavedesk.report;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import com.leavedesk.report.ReportResult.Column;
import com.leavedesk.report.ReportResult.Metric;

/**
 * Renders a report as PDF (REQ-RPT-11): organisation header, title, filters, generation time and author, a summary
 * block, then the table with its header row repeated on every page, zebra rows and right-aligned numbers. Every page
 * carries "Page X of Y". Text uses the bundled DejaVu Sans, embedded as a subset, which covers accented Latin names
 * and the rupee sign.
 */
@Component
public class PdfRenderer {

    static final String EMPTY = "No records match the selected filters.";

    private static final DateTimeFormatter GENERATED = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm",
            Locale.ENGLISH);
    private static final Color INK = new Color(0x1F, 0x29, 0x37);
    private static final Color MUTED = new Color(0x4B, 0x55, 0x63);
    private static final Color HEADER = new Color(0x1E, 0x3A, 0x5F);
    private static final Color ZEBRA = new Color(0xF1, 0xF5, 0xF9);
    private static final Color RULE = new Color(0xCB, 0xD5, 0xE1);
    /** Tables with more columns than this are printed on landscape pages. */
    private static final int PORTRAIT_COLUMNS = 6;

    private final BaseFont regular;
    private final BaseFont bold;

    public PdfRenderer() {
        regular = font("DejaVuSans.ttf");
        bold = font("DejaVuSans-Bold.ttf");
    }

    public byte[] render(ReportResult report) {
        boolean landscape = report.columns().size() > PORTRAIT_COLUMNS;
        Document document = new Document(landscape ? PageSize.A4.rotate() : PageSize.A4, 36, 36, 36, 48);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setPageEvent(new Footer(report.organisation().name() + " · " + report.title()));
        document.addTitle(report.title());
        document.addAuthor(report.generatedBy());
        document.addCreator("LeaveDesk");
        document.open();
        header(document, report);
        summary(document, report.summary());
        if (report.rows().isEmpty()) {
            document.add(paragraph(EMPTY, regular, 11, INK, 12));
        } else {
            document.add(table(report.columns(), report.rows(), landscape));
        }
        document.close();
        return out.toByteArray();
    }

    private void header(Document document, ReportResult report) {
        document.add(paragraph(report.organisation().name(), bold, 13, INK, 0));
        if (report.organisation().address() != null) {
            document.add(paragraph(report.organisation().address(), regular, 9, MUTED, 0));
        }
        document.add(paragraph(report.title(), bold, 17, INK, 8));
        document.add(paragraph(report.filters().stream().map(filter -> filter.label() + ": " + filter.value())
                .collect(Collectors.joining("    ")), regular, 9, INK, 4));
        document.add(paragraph("Generated " + GENERATED.format(report.generatedAt()) + " ("
                + report.generatedAt().getOffset() + ") by " + report.generatedBy(), regular, 9, MUTED, 2));
    }

    private void summary(Document document, List<Metric> metrics) {
        int perRow = Math.min(metrics.size(), 6);
        PdfPTable table = new PdfPTable(perRow);
        table.setWidthPercentage(100);
        table.setSpacingBefore(10);
        table.setSpacingAfter(10);
        for (Metric metric : metrics) {
            PdfPCell cell = new PdfPCell();
            cell.setBorder(Rectangle.BOX);
            cell.setBorderColor(RULE);
            cell.setPadding(5);
            cell.addElement(paragraph(metric.label(), regular, 8, MUTED, 0));
            cell.addElement(paragraph(Cells.text(metric.value()), bold, 11, INK, 0));
            table.addCell(cell);
        }
        table.completeRow();
        document.add(table);
    }

    private PdfPTable table(List<Column> columns, List<List<Object>> rows, boolean landscape) {
        float size = columns.size() > 10 ? 7 : landscape ? 8 : 9;
        PdfPTable table = new PdfPTable(columns.size());
        table.setWidthPercentage(100);
        table.setWidths(columns.stream().mapToInt(column -> column.type().isNumeric() ? 2 : 3).toArray());
        table.setHeaderRows(1);
        table.setSplitLate(false);
        Font headerFont = new Font(bold, size, Font.NORMAL, Color.WHITE);
        for (Column column : columns) {
            PdfPCell cell = cell(column.label(), headerFont, column.type().isNumeric());
            cell.setBackgroundColor(HEADER);
            table.addCell(cell);
        }
        Font bodyFont = new Font(regular, size, Font.NORMAL, INK);
        for (int i = 0; i < rows.size(); i++) {
            List<Object> row = rows.get(i);
            for (int c = 0; c < columns.size(); c++) {
                PdfPCell cell = cell(Cells.text(row.get(c)), bodyFont, columns.get(c).type().isNumeric());
                if (i % 2 == 1) {
                    cell.setBackgroundColor(ZEBRA);
                }
                table.addCell(cell);
            }
        }
        return table;
    }

    private static PdfPCell cell(String text, Font font, boolean numeric) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setHorizontalAlignment(numeric ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(3);
        cell.setBorderColor(RULE);
        cell.setBorderWidth(0.5f);
        return cell;
    }

    private static Paragraph paragraph(String text, BaseFont font, float size, Color color, float spacingBefore) {
        Paragraph paragraph = new Paragraph(text, new Font(font, size, Font.NORMAL, color));
        paragraph.setSpacingBefore(spacingBefore);
        return paragraph;
    }

    /** "Page X of Y": the total is written into a shared template once the document is complete. */
    private final class Footer extends PdfPageEventHelper {

        private static final float SIZE = 8;
        private final String caption;
        private PdfTemplate total;
        private int pages;

        Footer(String caption) {
            this.caption = caption;
        }

        @Override
        public void onOpenDocument(PdfWriter writer, Document document) {
            total = writer.getDirectContent().createTemplate(40, SIZE + 4);
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            pages++;
            PdfContentByte canvas = writer.getDirectContent();
            float y = document.bottom() - 24;
            float x = document.right() - 40;
            canvas.beginText();
            canvas.setFontAndSize(regular, SIZE);
            canvas.setColorFill(MUTED);
            canvas.showTextAligned(Element.ALIGN_LEFT, caption, document.left(), y, 0);
            canvas.showTextAligned(Element.ALIGN_RIGHT, "Page " + pages + " of ", x, y, 0);
            canvas.endText();
            canvas.addTemplate(total, x, y);
        }

        @Override
        public void onCloseDocument(PdfWriter writer, Document document) {
            total.beginText();
            total.setFontAndSize(regular, SIZE);
            total.setColorFill(MUTED);
            total.setTextMatrix(0, 0);
            total.showText(String.valueOf(pages));
            total.endText();
        }
    }

    private static BaseFont font(String file) {
        try (InputStream in = PdfRenderer.class.getResourceAsStream("fonts/" + file)) {
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot load the report font " + file, ex);
        }
    }
}
