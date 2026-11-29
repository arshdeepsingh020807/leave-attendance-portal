package com.leavedesk.dashboard;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceSummary;
import com.leavedesk.attendance.record.domain.DayStatus;
import com.leavedesk.dashboard.DashboardViews.DailyAttendance;
import com.leavedesk.dashboard.DashboardViews.MonthTrend;
import com.leavedesk.dashboard.DashboardViews.Workforce;
import com.leavedesk.report.ReportMath;

/** Trend series for the dashboards, computed from already-loaded records. */
public final class Trends {

    private Trends() {
    }

    /** An employment period; a null exit date means still employed. */
    public record Employment(LocalDate joined, LocalDate exited) {

        boolean employedOn(LocalDate date) {
            return !joined.isAfter(date) && (exited == null || !exited.isBefore(date));
        }
    }

    /** One point per calendar month from {@code first} to {@code last}, from one employee's days. */
    public static List<MonthTrend> months(List<AttendanceDay> days, YearMonth first, YearMonth last) {
        List<MonthTrend> trend = new ArrayList<>();
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            YearMonth current = month;
            List<AttendanceDay> inMonth = days.stream().filter(day -> YearMonth.from(day.date()).equals(current))
                    .toList();
            AttendanceSummary summary = AttendanceSummary.of(inMonth);
            int attended = (int) inMonth.stream().filter(day -> day.status().isAttended()).count();
            trend.add(new MonthTrend(month.toString(), attended, summary.late(), summary.averageMinutesPerDay()));
        }
        return trend;
    }

    /** Daily team attendance from each member's days over the same dates (all lists in date order). */
    public static List<DailyAttendance> daily(List<List<AttendanceDay>> members, LocalDate from, LocalDate to) {
        List<DailyAttendance> trend = new ArrayList<>();
        int index = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1), index++) {
            int attended = 0;
            int absent = 0;
            int onLeave = 0;
            for (List<AttendanceDay> days : members) {
                AttendanceDay day = days.get(index);
                attended += day.isWorkingDay() && day.status().isAttended() ? 1 : 0;
                absent += day.status() == DayStatus.ABSENT ? 1 : 0;
                onLeave += day.status().isLeave() ? 1 : 0;
            }
            trend.add(new DailyAttendance(date, attended, absent, onLeave,
                    ReportMath.percent(attended, attended + (long) absent)));
        }
        return trend;
    }

    /**
     * Head count on the last day of each month (today for the current month), joiners and leavers, for
     * {@code months} months ending with the current one.
     */
    public static List<Workforce> workforce(List<Employment> people, LocalDate today, int months) {
        List<Workforce> trend = new ArrayList<>();
        YearMonth current = YearMonth.from(today);
        for (YearMonth month = current.minusMonths(months - 1L); !month.isAfter(current); month = month.plusMonths(1)) {
            LocalDate end = month.equals(current) ? today : month.atEndOfMonth();
            YearMonth m = month;
            trend.add(new Workforce(month.toString(),
                    (int) people.stream().filter(person -> person.employedOn(end)).count(),
                    (int) people.stream().filter(person -> YearMonth.from(person.joined()).equals(m)).count(),
                    (int) people.stream().filter(person -> person.exited() != null
                            && YearMonth.from(person.exited()).equals(m)).count()));
        }
        return trend;
    }
}
