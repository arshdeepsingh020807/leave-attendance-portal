package com.leavedesk.attendance.record.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.schedule.WorkSchedule;

/**
 * Everything the attendance rules need to know about one employee's date: the schedule, whether the date is a
 * working day, the session of approved leave covering it (null if none) and the organisation's time zone.
 */
public record WorkDay(LocalDate date, DayKind kind, LeaveSession leave, WorkSchedule schedule, ZoneId zone) {

    /** Work is expected on working days unless approved leave covers the whole day. */
    public boolean expectsWork() {
        return kind == DayKind.WORKING && leave != LeaveSession.FULL_DAY;
    }

    public boolean hasHalfDayLeave() {
        return leave != null && leave.isHalfDay();
    }

    /** Start of the afternoon session: halfway between the schedule's start and end. */
    public LocalTime midpoint() {
        long span = Duration.between(schedule.getStartTime(), schedule.getEndTime()).toMinutes();
        return schedule.getStartTime().plusMinutes(span / 2);
    }

    /** A morning leave moves the expected arrival to the afternoon session. */
    public LocalTime expectedStart() {
        return leave == LeaveSession.FIRST_HALF ? midpoint() : schedule.getStartTime();
    }

    /** An afternoon leave moves the expected departure to the end of the morning session. */
    public LocalTime expectedEnd() {
        return leave == LeaveSession.SECOND_HALF ? midpoint() : schedule.getEndTime();
    }

    /** The instant a wall-clock time occurs on this date in the organisation's zone (DST gaps move forward). */
    public Instant at(LocalTime time) {
        return ZonedDateTime.of(date, time, zone).toInstant();
    }
}
