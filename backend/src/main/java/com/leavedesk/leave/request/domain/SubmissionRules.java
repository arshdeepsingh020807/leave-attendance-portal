package com.leavedesk.leave.request.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.type.LeaveType;

/**
 * The submission rules for a leave request, evaluated without side effects. The quote shows every problem at once;
 * submission rejects the first one.
 */
public final class SubmissionRules {

    private SubmissionRules() {
    }

    /** What the rules need to know about the request and the applicant. */
    public record Facts(LeaveType type, LocalDate start, LocalDate end, LeaveSession session, LocalDate today,
            LeaveDuration duration, boolean employeeActive, boolean hasManager, boolean overlapping,
            Balance balance) {
    }

    public record Problem(ErrorCode code, String message) {

        public ApiException toException() {
            return new ApiException(code, message);
        }
    }

    /** True when the range can be priced: it stays within one year and a half day covers a single date. */
    public static boolean priceable(LocalDate start, LocalDate end, LeaveSession session) {
        return start.getYear() == end.getYear() && (!session.isHalfDay() || start.equals(end));
    }

    public static List<Problem> check(Facts facts) {
        List<Problem> problems = new ArrayList<>();
        LeaveType type = facts.type();
        if (!type.isActive()) {
            rule(problems, type.getName() + " is no longer offered.");
        }
        if (facts.start().getYear() != facts.end().getYear()) {
            rule(problems, "Leave cannot run into the next year. Split the request at 31 December.");
        }
        if (facts.session().isHalfDay() && !facts.start().equals(facts.end())) {
            rule(problems, "A half day must start and end on the same date.");
        }
        if (facts.session().isHalfDay() && !type.isAllowHalfDay()) {
            rule(problems, type.getName() + " cannot be taken as a half day.");
        }
        LocalDate earliest = facts.today().minusDays(type.getMaxBackdateDays());
        if (facts.start().isBefore(earliest)) {
            rule(problems, type.getMaxBackdateDays() == 0
                    ? type.getName() + " cannot start in the past."
                    : type.getName() + " can start at most " + type.getMaxBackdateDays()
                            + " days in the past (on or after " + earliest + ").");
        }
        if (facts.duration() != null && facts.duration().isZero()) {
            rule(problems, "The selected dates contain no working days.");
        }
        Integer limit = type.getMaxConsecutiveDays();
        if (facts.duration() != null && limit != null
                && facts.duration().days().compareTo(BigDecimal.valueOf(limit)) > 0) {
            rule(problems, type.getName() + " can be taken for at most " + limit + " working days at a time.");
        }
        if (!facts.employeeActive()) {
            rule(problems, "Your employee record is inactive.");
        }
        if (!facts.hasManager()) {
            problems.add(new Problem(ErrorCode.NO_MANAGER, ErrorCode.NO_MANAGER.defaultMessage()));
        }
        if (facts.overlapping()) {
            problems.add(new Problem(ErrorCode.LEAVE_OVERLAP,
                    "These dates overlap another leave request that is pending or approved."));
        }
        if (facts.duration() != null && facts.balance() != null && !facts.balance().covers(facts.duration().days())) {
            problems.add(new Problem(ErrorCode.INSUFFICIENT_BALANCE, "You have " + facts.balance().available()
                    + " days of " + type.getName() + " available; this request needs " + facts.duration().days()
                    + "."));
        }
        return problems;
    }

    private static void rule(List<Problem> problems, String message) {
        problems.add(new Problem(ErrorCode.BUSINESS_RULE, message));
    }
}
