package com.leavedesk.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** The one place report cells become text, so JSON, CSV and PDF show identical values. */
public final class Cells {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** Human-readable dates for headers and filter summaries. */
    public static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private Cells() {
    }

    /** Text for CSV and PDF; empty for a missing value. */
    public static String text(Object value) {
        return switch (value) {
            case null -> "";
            case BigDecimal decimal -> decimal.toPlainString();
            case LocalDate date -> date.toString();
            case LocalTime time -> TIME.format(time);
            case LocalDateTime dateTime -> DATE_TIME.format(dateTime);
            default -> value.toString();
        };
    }

    /** The JSON value: numbers stay numbers, everything else is the same text as in the exports. */
    public static Object json(Object value) {
        return value == null || value instanceof Number ? value : text(value);
    }
}
