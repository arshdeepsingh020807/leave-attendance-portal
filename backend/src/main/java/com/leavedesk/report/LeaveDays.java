package com.leavedesk.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.schedule.WorkSchedule;

/** The part of a leave request that falls inside a report period, in working days. */
public final class LeaveDays {

    private LeaveDays() {
    }

    /**
     * A request wholly inside the period counts its stored duration, which already reflects half days and later
     * holiday recalculations. A request crossing the period's edge counts the working days of the employee's
     * schedule inside the period (half-day requests cover a single date, so they are always wholly inside or out).
     *
     * @param holidays holidays covering at least the period
     */
    public static BigDecimal inPeriod(LocalDate start, LocalDate end, BigDecimal storedDays, LocalDate from,
            LocalDate to, WorkSchedule schedule, Map<LocalDate, Holiday> holidays) {
        if (!start.isBefore(from) && !end.isAfter(to)) {
            return ReportMath.days(storedDays);
        }
        LocalDate first = start.isBefore(from) ? from : start;
        LocalDate last = end.isAfter(to) ? to : end;
        long working = first.isAfter(last) ? 0 : first.datesUntil(last.plusDays(1))
                .filter(date -> WorkingCalendar.kindOf(schedule, date, holidays) == DayKind.WORKING).count();
        return ReportMath.days(BigDecimal.valueOf(working));
    }
}
