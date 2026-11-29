package com.leavedesk.report;

import java.util.Map;
import java.util.Set;

import com.leavedesk.attendance.record.domain.ApprovedLeave;
import com.leavedesk.attendance.record.domain.DayStatus;

/** English labels for the codes stored in the database, as printed in reports. */
public final class Labels {

    /** Every status a leave request can have. */
    public static final Set<String> LEAVE_STATUSES = Set.of("PENDING_MANAGER", "PENDING_HR", "APPROVED",
            "REJECTED_BY_MANAGER", "REJECTED_BY_HR", "CANCELLED");

    private static final Map<String, String> LEAVE_STATUS = Map.of(
            "PENDING_MANAGER", "Pending manager",
            "PENDING_HR", "Pending HR",
            "APPROVED", "Approved",
            "REJECTED_BY_MANAGER", "Rejected by manager",
            "REJECTED_BY_HR", "Rejected by HR",
            "CANCELLED", "Cancelled");

    private static final Map<String, String> ACTION = Map.of(
            "SUBMIT", "Submitted",
            "APPROVE", "Approved",
            "REJECT", "Rejected",
            "CANCEL", "Cancelled",
            "CURTAIL", "Curtailed",
            "REQUOTE", "Recalculated");

    private static final Map<String, String> ROLE = Map.of(
            "EMPLOYEE", "Employee",
            "MANAGER", "Manager",
            "HR", "HR",
            "ADMIN", "Administrator",
            "ADMIN_AS_HR", "Administrator as HR",
            "SYSTEM", "System");

    private static final Map<String, String> SESSION = Map.of(
            "FULL_DAY", "Full day",
            "FIRST_HALF", "First half",
            "SECOND_HALF", "Second half");

    private Labels() {
    }

    public static String leaveStatus(String code) {
        return label(LEAVE_STATUS, code);
    }

    public static String action(String code) {
        return label(ACTION, code);
    }

    public static String role(String code) {
        return label(ROLE, code);
    }

    public static String session(String code) {
        return label(SESSION, code);
    }

    /** "Casual leave" for a full day, "Casual leave (first half)" for half a day. */
    public static String leave(ApprovedLeave leave) {
        return leave == null ? null : leave.isFullDay() ? leave.type()
                : leave.type() + " (" + session(leave.session().name()).toLowerCase() + ")";
    }

    public static String day(DayStatus status) {
        return switch (status) {
            case PRESENT -> "Present";
            case HALF_DAY -> "Half day";
            case SHORT_DAY -> "Short day";
            case WORKED_HOLIDAY -> "Worked on a day off";
            case MISSING_CHECKOUT -> "Missing check-out";
            case IN_PROGRESS -> "In progress";
            case ABSENT -> "Absent";
            case ON_LEAVE -> "On leave";
            case HALF_DAY_LEAVE -> "Half-day leave";
            case HOLIDAY -> "Holiday";
            case WEEKEND -> "Weekend";
            case NOT_CHECKED_IN -> "Not checked in";
            case UPCOMING -> "Upcoming";
            case NOT_JOINED -> "Not employed";
        };
    }

    private static String label(Map<String, String> labels, String code) {
        return code == null ? null : labels.getOrDefault(code, code);
    }
}
