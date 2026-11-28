package com.leavedesk.attendance.record.domain;

/** Approved leave on one date: the leave type's name and the session it covers. */
public record ApprovedLeave(String type, LeaveSession session) {

    /** A morning and an afternoon request on the same date together cover the whole day. */
    public ApprovedLeave combine(ApprovedLeave other) {
        return session == other.session ? this : new ApprovedLeave(type, LeaveSession.FULL_DAY);
    }

    public boolean isFullDay() {
        return session == LeaveSession.FULL_DAY;
    }
}
