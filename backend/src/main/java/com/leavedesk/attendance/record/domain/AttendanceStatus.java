package com.leavedesk.attendance.record.domain;

/** Stored outcome of a closed attendance day. Open days have no status until check-out or a correction. */
public enum AttendanceStatus {
    PRESENT, HALF_DAY, SHORT_DAY, WORKED_HOLIDAY
}
