package com.leavedesk.leave.request.domain;

public enum LeaveSession {
    FULL_DAY, FIRST_HALF, SECOND_HALF;

    public boolean isHalfDay() {
        return this != FULL_DAY;
    }
}
