package com.leavedesk.attendance.record.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.leavedesk.holiday.WorkingCalendar.DayKind;

/**
 * One date of an employee's attendance history. Days without a record (absent, leave, weekend, holiday, upcoming)
 * are derived here when read and are never written to the database.
 *
 * @param leave approved leave covering the date, or null
 * @param holiday the holiday's name, or null
 */
public record AttendanceDay(LocalDate date, DayKind kind, DayStatus status, OffsetDateTime checkIn,
        OffsetDateTime checkOut, Integer workedMinutes, boolean late, boolean earlyDeparture, ApprovedLeave leave,
        String holiday) {

    /**
     * @param employed whether the date falls within the employee's employment period
     * @param record the stored record for the date, or null
     */
    public static AttendanceDay derive(LocalDate date, LocalDate today, boolean employed, DayKind kind,
            String holiday, ApprovedLeave leave, RecordState record, ZoneId zone) {
        if (record != null) {
            return new AttendanceDay(date, kind, record.dayStatus(today), offset(record.checkIn(), zone),
                    offset(record.checkOut(), zone), record.workedMinutes(), record.late(), record.earlyDeparture(),
                    leave, holiday);
        }
        DayStatus status = withoutRecord(date, today, employed, kind, leave);
        return new AttendanceDay(date, kind, status, null, null, null, false, false, leave, holiday);
    }

    private static DayStatus withoutRecord(LocalDate date, LocalDate today, boolean employed, DayKind kind,
            ApprovedLeave leave) {
        if (!employed) {
            return DayStatus.NOT_JOINED;
        }
        if (kind == DayKind.HOLIDAY) {
            return DayStatus.HOLIDAY;
        }
        if (kind == DayKind.WEEKEND) {
            return DayStatus.WEEKEND;
        }
        if (leave != null) {
            return leave.isFullDay() ? DayStatus.ON_LEAVE : DayStatus.HALF_DAY_LEAVE;
        }
        if (date.isAfter(today)) {
            return DayStatus.UPCOMING;
        }
        return date.isEqual(today) ? DayStatus.NOT_CHECKED_IN : DayStatus.ABSENT;
    }

    /** A working day within the employment period. */
    public boolean isWorkingDay() {
        return kind == DayKind.WORKING && status != DayStatus.NOT_JOINED;
    }

    private static OffsetDateTime offset(Instant instant, ZoneId zone) {
        return instant == null ? null : instant.atZone(zone).toOffsetDateTime();
    }
}
