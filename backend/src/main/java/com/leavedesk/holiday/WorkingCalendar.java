package com.leavedesk.holiday;

import java.time.LocalDate;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.schedule.WorkSchedule;

/** Decides which dates are working days for a schedule, taking weekends and holidays into account. */
@Service
public class WorkingCalendar {

    private final HolidayRepository holidays;

    public WorkingCalendar(HolidayRepository holidays) {
        this.holidays = holidays;
    }

    /** Holidays in the inclusive range, keyed by date. */
    @Transactional(readOnly = true)
    public Map<LocalDate, Holiday> holidaysBetween(LocalDate from, LocalDate to) {
        return holidays.findByDateBetweenOrderByDate(from, to).stream()
                .collect(Collectors.toMap(Holiday::getDate, Function.identity()));
    }

    @Transactional(readOnly = true)
    public DayKind kindOf(WorkSchedule schedule, LocalDate date) {
        return kindOf(schedule, date, holidaysBetween(date, date));
    }

    public static DayKind kindOf(WorkSchedule schedule, LocalDate date, Map<LocalDate, Holiday> holidays) {
        if (holidays.containsKey(date)) {
            return DayKind.HOLIDAY;
        }
        return schedule.isWorkingDay(date.getDayOfWeek()) ? DayKind.WORKING : DayKind.WEEKEND;
    }

    public enum DayKind {
        WORKING, WEEKEND, HOLIDAY
    }
}
