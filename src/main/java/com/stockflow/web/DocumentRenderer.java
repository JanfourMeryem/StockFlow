
package com.stockflow.web;

import com.stockflow.service.DocumentService.Table;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class DocumentRenderer {
    private DocumentRenderer() {}

    static byte[] csv(Table table) throws IOException {
        var out = new StringWriter();
        try (var printer = new CSVPrinter(out, CSVFormat.DEFAULT.builder().setDelimiter(';').get())) {
            printer.printRecord(table.headers());
            for (var row : table.rows()) {
                printer.printRecord(row.stream().map(DocumentRenderer::safeSpreadsheetText).toList());
            }
        }
        return ("\uFEFF" + out).getBytes(StandardCharsets.UTF_8);
    }

    static byte[] xlsx(Table table) throws IOException {
        try (var workbook = new SXSSFWorkbook(100); var out = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("StockFlow");
            var header = sheet.createRow(0);
            for (int col = 0; col < table.headers().size(); col++) {
                header.createCell(col).setCellValue(table.headers().get(col));
                sheet.setColumnWidth(col, 20 * 256);
            }
            sheet.createFreezePane(0, 1);
            int position = 1;
            for (var row : table.rows()) {
                var entry = sheet.createRow(position++);
                for (int col = 0; col < row.size(); col++) {
                    entry.createCell(col).setCellValue(row.get(col));
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }

    static byte[] pdf(Table table) throws IOException {
        try (var document = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            int start = 0;
            do {
                var size = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
                var page = new PDPage(size);
                document.addPage(page);
                try (var stream = new PDPageContentStream(document, page)) {
                    stream.setNonStrokingColor(22 / 255f, 52 / 255f, 90 / 255f);
                    print(stream, bold, 12, 30, size.getHeight() - 36, "UEMF Stock");
                    print(stream, bold, 18, 30, size.getHeight() - 66, table.title());
                    float width = (size.getWidth() - 60) / table.headers().size();
                    float height = size.getHeight() - 100;
                    line(stream, bold, table.headers(), width, height);
                    for (int index = start; index < Math.min(start + 28, table.rows().size()); index++) {
                        height -= 16;
                        line(stream, regular, table.rows().get(index), width, height);
                    }
                    print(stream, regular, 9, 30, 30, "Page " + document.getNumberOfPages());
                }
                start += 28;
            } while (start < table.rows().size());
            document.save(out);
            return out.toByteArray();
        }
    }

    private static void line(PDPageContentStream stream, PDFont font, List<String> row, float width, float height) throws IOException {
        for (int i = 0; i < row.size(); i++) {
            String cell = supported(font, row.get(i));
            if (font.getStringWidth(cell) * .009f > width - 6) {
                while (!cell.isEmpty() && font.getStringWidth(cell + "…") * .009f > width - 6) {
                    cell = cell.substring(0, cell.length() - 1);
                }
                cell += "…";
            }
            print(stream, font, 9, 30 + i * width, height, cell);
        }
    }

    private static void print(PDPageContentStream stream, PDFont font, float size, float x, float y, String text) throws IOException {
        stream.beginText();
        stream.setFont(font, size);
        stream.newLineAtOffset(x, y);
        stream.showText(supported(font, text));
        stream.endText();
    }

    private static String supported(PDFont font, String value) {
        var text = new StringBuilder();
        value.codePoints().forEach(codePoint -> {
            String cell = Character.isISOControl(codePoint) ? " " : Character.toString(codePoint);
            try {
                font.encode(cell);
                text.append(cell);
            } catch (IOException | IllegalArgumentException exception) {
                text.append('?');
            }
        });
        return text.toString();
    }

    private static String safeSpreadsheetText(String value) {
        var trimmed = value.stripLeading();
        return !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0 ? "'" + value : value;
    }
}
