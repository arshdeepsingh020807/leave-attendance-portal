package com.leavedesk.attendance.record.domain;

import java.util.List;
import java.util.function.Predicate;

/**
 * Head counts for one date across a team.
 *
 * @param present members who checked in, including open and missing check-outs
 * @param onLeave members on full-day or half-day leave who did not check in
 * @param absent members with no record on a past working day
 * @param notCheckedIn members expected today who have not checked in yet
 */
public record TeamSummary(int present, int onLeave, int absent, int notCheckedIn, int late) {

    public static TeamSummary of(List<AttendanceDay> days) {
        return new TeamSummary(count(days, day -> day.status().isAttended()),
                count(days, day -> day.status().isLeave()),
                count(days, day -> day.status() == DayStatus.ABSENT),
                count(days, day -> day.status() == DayStatus.NOT_CHECKED_IN),
                count(days, AttendanceDay::late));
    }

    private static int count(List<AttendanceDay> days, Predicate<AttendanceDay> filter) {
        return (int) days.stream().filter(filter).count();
    }
}
