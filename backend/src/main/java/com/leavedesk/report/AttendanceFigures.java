package com.leavedesk.report;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceSummary;
import com.leavedesk.attendance.record.domain.DayStatus;
import com.leavedesk.attendance.record.domain.WorkDay;
import com.leavedesk.schedule.WorkSchedule;

/**
 * Report figures for one employee's days, built on the attendance module's own {@link AttendanceSummary} so reports
 * match the attendance pages.
 *
 * @param attended working days on which the employee came in (including open and missing check-outs)
 * @param closedDays days with recorded worked time, including work on days off
 * @param belowFullDay closed working days that ended as a half or short day
 */
public record AttendanceFigures(AttendanceSummary summary, int attended, int closedDays, int belowFullDay) {

    public static AttendanceFigures of(List<AttendanceDay> days) {
        int attended = 0;
        int closed = 0;
        int below = 0;
        for (AttendanceDay day : days) {
            if (day.isWorkingDay() && day.status().isAttended()) {
                attended++;
            }
            if (day.workedMinutes() != null) {
                closed++;
            }
            if (day.status() == DayStatus.HALF_DAY || day.status() == DayStatus.SHORT_DAY) {
                below++;
            }
        }
        return new AttendanceFigures(AttendanceSummary.of(days), attended, closed, below);
    }

    /**
     * Days attended out of the days the employee was expected and the outcome is known (attended or absent). Leave,
     * days off and today before check-in are left out.
     */
    public BigDecimal attendanceRate() {
        return ReportMath.percent(attended, attended + (long) summary.absent());
    }

    public BigDecimal absenceRate() {
        return ReportMath.percent(summary.absent(), attended + (long) summary.absent());
    }

    public BigDecimal workedHours() {
        return ReportMath.hours(summary.workedMinutes());
    }

    public BigDecimal averageHours() {
        return ReportMath.averageHours(summary.workedMinutes(), closedDays);
    }

    public BigDecimal leaveDays() {
        return ReportMath.days(summary.leaveDays());
    }

    /** The scheduled start for the day: the afternoon session's start when the morning is on approved leave. */
    public static LocalTime scheduledStart(AttendanceDay day, WorkSchedule schedule, ZoneId zone) {
        return workDay(day, schedule, zone).expectedStart();
    }

    /** Whole minutes from the scheduled start to the check-in, compared at minute precision like the late rule. */
    public static long minutesAfterStart(AttendanceDay day, WorkSchedule schedule, ZoneId zone) {
        WorkDay workDay = workDay(day, schedule, zone);
        return Duration.between(workDay.at(workDay.expectedStart()),
                day.checkIn().toInstant().truncatedTo(ChronoUnit.MINUTES)).toMinutes();
    }

    private static WorkDay workDay(AttendanceDay day, WorkSchedule schedule, ZoneId zone) {
        return new WorkDay(day.date(), day.kind(), day.leave() == null ? null : day.leave().session(), schedule, zone);
    }
}
