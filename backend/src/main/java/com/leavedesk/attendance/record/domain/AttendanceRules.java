package com.leavedesk.attendance.record.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.leavedesk.holiday.WorkingCalendar.DayKind;

/**
 * The single source of truth for how a check-in and check-out translate into worked minutes, a day status, late
 * arrival and early departure. Self-service, corrections and HR edits all use it.
 *
 * <p>Times are compared at minute precision, matching what people see on screen: a check-in at 09:45:59 with a
 * 09:30 start and 15 minutes' grace is on time.
 */
public final class AttendanceRules {

    private AttendanceRules() {
    }

    public record Assessment(int workedMinutes, AttendanceStatus status, boolean late, boolean earlyDeparture) {
    }

    public static Assessment assess(WorkDay day, Instant checkIn, Instant checkOut) {
        int worked = workedMinutes(checkIn, checkOut);
        return new Assessment(worked, status(day, worked), isLate(day, checkIn), isEarlyDeparture(day, checkOut));
    }

    /** Late means after the expected start plus grace, on days when work is expected. */
    public static boolean isLate(WorkDay day, Instant checkIn) {
        if (!day.expectsWork()) {
            return false;
        }
        Instant deadline = day.at(day.expectedStart()).plus(Duration.ofMinutes(day.schedule().getGraceMinutes()));
        return minute(checkIn).isAfter(deadline);
    }

    public static boolean isEarlyDeparture(WorkDay day, Instant checkOut) {
        return day.expectsWork() && minute(checkOut).isBefore(day.at(day.expectedEnd()));
    }

    /**
     * Work on a weekend or holiday is always recorded as worked holiday (eligible for comp-off). On working days the
     * schedule's thresholds apply, halved when half of the day is on approved leave.
     */
    public static AttendanceStatus status(WorkDay day, int workedMinutes) {
        if (day.kind() != DayKind.WORKING) {
            return AttendanceStatus.WORKED_HOLIDAY;
        }
        int scale = day.hasHalfDayLeave() ? 2 : 1;
        if (workedMinutes * scale >= day.schedule().getFullDayMinutes()) {
            return AttendanceStatus.PRESENT;
        }
        return workedMinutes * scale >= day.schedule().getHalfDayMinutes()
                ? AttendanceStatus.HALF_DAY : AttendanceStatus.SHORT_DAY;
    }

    public static int workedMinutes(Instant checkIn, Instant checkOut) {
        return Math.toIntExact(Duration.between(checkIn, checkOut).toMinutes());
    }

    private static Instant minute(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MINUTES);
    }
}
