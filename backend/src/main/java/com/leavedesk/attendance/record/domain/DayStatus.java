package com.leavedesk.attendance.record.domain;

/**
 * The status shown for a date. The first four mirror a closed record; the others are derived when the day is read
 * and are never stored.
 */
public enum DayStatus {
    PRESENT, HALF_DAY, SHORT_DAY, WORKED_HOLIDAY,
    /** An open record on a past date: the employee forgot to check out. */
    MISSING_CHECKOUT,
    /** Checked in today and not yet checked out. */
    IN_PROGRESS,
    ABSENT, ON_LEAVE, HALF_DAY_LEAVE, HOLIDAY, WEEKEND,
    /** A working day today with no check-in yet. */
    NOT_CHECKED_IN,
    UPCOMING,
    /** Outside the employment period (before joining or after the exit date). */
    NOT_JOINED;

    public static DayStatus of(AttendanceStatus status) {
        return valueOf(status.name());
    }

    /** The employee came to work; the day may still be open. */
    public boolean isAttended() {
        return ordinal() <= IN_PROGRESS.ordinal();
    }

    public boolean isLeave() {
        return this == ON_LEAVE || this == HALF_DAY_LEAVE;
    }
}
