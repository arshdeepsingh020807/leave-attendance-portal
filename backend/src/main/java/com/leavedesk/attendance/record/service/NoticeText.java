package com.leavedesk.attendance.record.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Wording helpers for attendance notifications and audit summaries. */
public final class NoticeText {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);
    private static final int MAX_QUOTE = 200;

    private NoticeText() {
    }

    /** For example "25 Nov 2026". */
    public static String date(LocalDate date) {
        return DATE.format(date);
    }

    /** Keeps quoted reasons and remarks short enough for a notification body. */
    public static String quote(String text) {
        return text.length() <= MAX_QUOTE ? text : text.substring(0, MAX_QUOTE - 1) + "…";
    }
}
