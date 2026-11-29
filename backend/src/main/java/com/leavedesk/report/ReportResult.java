package com.leavedesk.report;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

/**
 * A generated report, independent of its output format. JSON, CSV and PDF are all rendered from the same instance, so
 * every format shows the same rows. Cells hold String, Integer, Long, BigDecimal, LocalDate, LocalTime or
 * LocalDateTime (already in the organisation's zone) values, or null; {@link Cells} formats them.
 *
 * @param from first date of the period (1 January for a yearly report)
 * @param to last date of the period, inclusive
 */
public record ReportResult(ReportType type, LocalDate from, LocalDate to, String title, Organisation organisation,
        OffsetDateTime generatedAt, String generatedBy, List<Filter> filters, List<Metric> summary,
        List<Column> columns, List<List<Object>> rows) {

    public record Organisation(String name, String address) {
    }

    public record Filter(String label, String value) {
    }

    /** @param value an Integer, Long, BigDecimal or String */
    public record Metric(String label, Object value) {
    }

    public record Column(String key, String label, ColumnType type) {
    }

    public enum ColumnType {
        TEXT, NUMBER, DATE, TIME, DATETIME;

        public boolean isNumeric() {
            return this == NUMBER;
        }
    }

    /** What a report builder produces: the table and its summary. */
    public record Content(List<Column> columns, List<List<Object>> rows, List<Metric> summary) {

        /** Exports beyond this size are refused rather than truncated, so no file silently misses rows. */
        public static final int MAX_ROWS = 20_000;

        public Content {
            requireRowLimit(rows.size());
        }

        public static void requireRowLimit(int rows) {
            if (rows > MAX_ROWS) {
                throw new ApiException(ErrorCode.REPORT_TOO_LARGE, "This report would have more than "
                        + String.format("%,d", MAX_ROWS) + " rows. Narrow the dates or filters.");
            }
        }
    }

    public static Column text(String key, String label) {
        return new Column(key, label, ColumnType.TEXT);
    }

    public static Column number(String key, String label) {
        return new Column(key, label, ColumnType.NUMBER);
    }

    public static Column column(String key, String label, ColumnType type) {
        return new Column(key, label, type);
    }
}
