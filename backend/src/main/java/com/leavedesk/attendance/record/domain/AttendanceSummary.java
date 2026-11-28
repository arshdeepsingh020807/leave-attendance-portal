package com.leavedesk.attendance.record.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * Totals over a run of {@link AttendanceDay}s.
 *
 * @param workingDays working days within the employment period (past and future)
 * @param leaveDays approved leave on working days; half-day leave counts 0.5
 * @param workedMinutes minutes worked on closed days
 * @param averageMinutesPerDay worked minutes divided by the number of closed days (0 when there are none)
 */
public record AttendanceSummary(int workingDays, int present, int halfDays, int shortDays, int workedHolidays,
        int absent, BigDecimal leaveDays, int late, int earlyDepartures, int missingCheckouts, long workedMinutes,
        long averageMinutesPerDay) {

    private static final BigDecimal HALF = new BigDecimal("0.5");

    public static AttendanceSummary of(List<AttendanceDay> days) {
        int closedDays = 0;
        long worked = 0;
        BigDecimal leaveDays = BigDecimal.ZERO.setScale(1);
        for (AttendanceDay day : days) {
            if (day.workedMinutes() != null) {
                closedDays++;
                worked += day.workedMinutes();
            }
            if (day.leave() != null && day.isWorkingDay()) {
                leaveDays = leaveDays.add(day.leave().isFullDay() ? BigDecimal.ONE : HALF);
            }
        }
        return new AttendanceSummary(
                (int) days.stream().filter(AttendanceDay::isWorkingDay).count(),
                count(days, DayStatus.PRESENT), count(days, DayStatus.HALF_DAY), count(days, DayStatus.SHORT_DAY),
                count(days, DayStatus.WORKED_HOLIDAY), count(days, DayStatus.ABSENT), leaveDays,
                (int) days.stream().filter(AttendanceDay::late).count(),
                (int) days.stream().filter(AttendanceDay::earlyDeparture).count(),
                count(days, DayStatus.MISSING_CHECKOUT), worked, closedDays == 0 ? 0 : worked / closedDays);
    }

    private static int count(List<AttendanceDay> days, DayStatus status) {
        return (int) days.stream().filter(day -> day.status() == status).count();
    }
}
