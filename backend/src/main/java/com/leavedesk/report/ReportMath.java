package com.leavedesk.report;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Rounding rules shared by every report: hours and leave days to 2 decimals, percentages and averages to 1. */
public final class ReportMath {

    private static final BigDecimal SIXTY = BigDecimal.valueOf(60);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private ReportMath() {
    }

    public static BigDecimal hours(long minutes) {
        return BigDecimal.valueOf(minutes).divide(SIXTY, 2, RoundingMode.HALF_UP);
    }

    /** Average hours per day from the exact total, 0 when there are no days. */
    public static BigDecimal averageHours(long minutes, int days) {
        return days == 0 ? hours(0)
                : BigDecimal.valueOf(minutes).divide(SIXTY.multiply(BigDecimal.valueOf(days)), 2, RoundingMode.HALF_UP);
    }

    /** {@code part} as a percentage of {@code whole}, or null when the whole is 0 (there is nothing to measure). */
    public static BigDecimal percent(long part, long whole) {
        return whole == 0 ? null
                : BigDecimal.valueOf(part).multiply(HUNDRED).divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }

    /** Mean to one decimal, or null for an empty set. */
    public static BigDecimal average(long total, int count) {
        return count == 0 ? null : BigDecimal.valueOf(total).divide(BigDecimal.valueOf(count), 1, RoundingMode.HALF_UP);
    }

    public static BigDecimal days(BigDecimal days) {
        return days.setScale(2, RoundingMode.HALF_UP);
    }
}
