package com.leavedesk.report;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/**
 * RFC 4180 CSV (REQ-RPT-10): a header row of column labels, CRLF line endings, fields quoted when they contain a comma,
 * quote, CR or LF, embedded quotes doubled, and UTF-8 with a byte-order mark so Excel detects the encoding.
 *
 * <p>Text that a spreadsheet would run as a formula (starting with =, +, -, @, tab or CR) is prefixed with a single
 * quote. Numbers are written as numbers, so a negative balance adjustment stays a negative number.
 */
public final class CsvWriter {

    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final String CRLF = "\r\n";

    private CsvWriter() {
    }

    public static byte[] write(List<ReportResult.Column> columns, List<List<Object>> rows) {
        StringBuilder csv = new StringBuilder();
        csv.append(columns.stream().map(column -> field(column.label())).collect(Collectors.joining(","))).append(CRLF);
        for (List<Object> row : rows) {
            csv.append(row.stream().map(CsvWriter::cell).collect(Collectors.joining(","))).append(CRLF);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(BOM);
        out.writeBytes(csv.toString().getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    static String cell(Object value) {
        return value instanceof Number number ? Cells.text(number) : field(Cells.text(value));
    }

    static String field(String text) {
        String safe = isFormula(text) ? "'" + text : text;
        boolean quote = safe.indexOf(',') >= 0 || safe.indexOf('"') >= 0 || safe.indexOf('\r') >= 0
                || safe.indexOf('\n') >= 0;
        return quote ? '"' + safe.replace("\"", "\"\"") + '"' : safe;
    }

    private static boolean isFormula(String text) {
        return !text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0;
    }
}
