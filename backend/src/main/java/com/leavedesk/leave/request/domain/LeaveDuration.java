package com.leavedesk.leave.request.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.schedule.WorkSchedule;

/**
 * How many leave days a date range costs: the employee's working days in the range, excluding weekends (per their
 * schedule) and holidays. A half day counts 0.5 when it falls on a working day.
 */
public record LeaveDuration(BigDecimal days, List<LocalDate> workingDates, List<ExcludedDate> excludedDates) {

    private static final BigDecimal HALF = new BigDecimal("0.50");

    public static LeaveDuration of(LocalDate start, LocalDate end, LeaveSession session, WorkSchedule schedule,
            Map<LocalDate, Holiday> holidays) {
        if (end.isBefore(start) || session.isHalfDay() && !end.equals(start)) {
            throw new IllegalArgumentException("Invalid range " + start + " to " + end + " for " + session);
        }
        List<LocalDate> working = new ArrayList<>();
        List<ExcludedDate> excluded = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            DayKind kind = WorkingCalendar.kindOf(schedule, date, holidays);
            switch (kind) {
                case WORKING -> working.add(date);
                case HOLIDAY -> excluded.add(new ExcludedDate(date, DayKind.HOLIDAY, holidays.get(date).getName()));
                case WEEKEND -> excluded.add(new ExcludedDate(date, DayKind.WEEKEND, null));
            }
        }
        BigDecimal days = session.isHalfDay() && !working.isEmpty() ? HALF
                : BigDecimal.valueOf(working.size()).setScale(2);
        return new LeaveDuration(days, List.copyOf(working), List.copyOf(excluded));
    }

    public boolean isZero() {
        return days.signum() == 0;
    }

    /** A date in the range that costs nothing, with the holiday name when it is a holiday. */
    public record ExcludedDate(LocalDate date, DayKind reason, String name) {
    }
}
