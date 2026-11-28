package com.leavedesk.attendance.record.domain;

/** The part of a day covered by approved leave, mirroring {@code leave_request.session}. */
public enum LeaveSession {
    FULL_DAY, FIRST_HALF, SECOND_HALF;

    public boolean isHalfDay() {
        return this != FULL_DAY;
    }
}
