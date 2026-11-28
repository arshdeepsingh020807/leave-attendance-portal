package com.leavedesk.leave.request.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.request.domain.SubmissionRules.Facts;
import com.leavedesk.leave.request.domain.SubmissionRules.Problem;
import com.leavedesk.leave.type.LeaveType;
import com.leavedesk.schedule.WorkSchedule;

@Tag("REQ-LV-05")
class SubmissionRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 10);
    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);
    private static final WorkSchedule WEEKDAYS = new WorkSchedule("Test", LocalTime.of(9, 0), LocalTime.of(17, 0),
            15, 240, 480, EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));

    private static LeaveType casual() {
        LeaveType type = new LeaveType("CL", "Casual leave", false);
        type.setRequiresBalance(true);
        type.setAllowHalfDay(true);
        type.setMaxConsecutiveDays(3);
        return type;
    }

    private static Balance balance(String available, boolean capped) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        return new Balance(1, 1, 1, 2026, capped, new BigDecimal(available).setScale(2), zero, zero, zero, zero);
    }

    private static LeaveDuration duration(LocalDate start, LocalDate end, LeaveSession session) {
        return LeaveDuration.of(start, end, session, WEEKDAYS, Map.of());
    }

    private static List<Problem> check(LeaveType type, LocalDate start, LocalDate end, LeaveSession session,
            Balance balance) {
        LeaveDuration duration = SubmissionRules.priceable(start, end, session) ? duration(start, end, session) : null;
        return SubmissionRules.check(new Facts(type, start, end, session, TODAY, duration, true, true, false,
                balance));
    }

    @Test
    void aValidRequestHasNoProblems() {
        assertThat(check(casual(), MONDAY, MONDAY.plusDays(2), LeaveSession.FULL_DAY, balance("3", true))).isEmpty();
        assertThat(check(casual(), MONDAY, MONDAY, LeaveSession.SECOND_HALF, balance("0.5", true))).isEmpty();
    }

    @Test
    void crossYearRequestsMustBeSplit() {
        LocalDate start = LocalDate.of(2026, 12, 31);
        assertThat(SubmissionRules.priceable(start, start.plusDays(1), LeaveSession.FULL_DAY)).isFalse();
        assertThat(check(casual(), start, start.plusDays(1), LeaveSession.FULL_DAY, null))
                .extracting(Problem::message).containsExactly(
                        "Leave cannot run into the next year. Split the request at 31 December.");
    }

    @Test
    void halfDaysCoverOneDateAndOnlyWhenAllowed() {
        assertThat(SubmissionRules.priceable(MONDAY, MONDAY.plusDays(1), LeaveSession.FIRST_HALF)).isFalse();
        assertThat(SubmissionRules.priceable(MONDAY, MONDAY, LeaveSession.FIRST_HALF)).isTrue();
        assertThat(check(casual(), MONDAY, MONDAY.plusDays(1), LeaveSession.FIRST_HALF, null))
                .extracting(Problem::message).containsExactly("A half day must start and end on the same date.");
        LeaveType noHalves = casual();
        noHalves.setAllowHalfDay(false);
        assertThat(check(noHalves, MONDAY, MONDAY, LeaveSession.FIRST_HALF, balance("5", true)))
                .extracting(Problem::message).containsExactly("Casual leave cannot be taken as a half day.");
        assertThat(check(noHalves, MONDAY, MONDAY, LeaveSession.FULL_DAY, balance("5", true))).isEmpty();
    }

    @Test
    void backDatingIsLimitedPerType() {
        assertThat(check(casual(), TODAY, TODAY, LeaveSession.FULL_DAY, balance("5", true))).isEmpty();
        assertThat(check(casual(), TODAY.minusDays(1), TODAY.minusDays(1), LeaveSession.FULL_DAY, balance("5", true)))
                .extracting(Problem::message).containsExactly("Casual leave cannot start in the past.");
        LeaveType sick = casual();
        sick.setMaxBackdateDays(7);
        assertThat(check(sick, TODAY.minusDays(7), TODAY.minusDays(7), LeaveSession.FULL_DAY, balance("5", true)))
                .isEmpty();
        assertThat(check(sick, TODAY.minusDays(8), TODAY.minusDays(8), LeaveSession.FULL_DAY, balance("5", true)))
                .extracting(Problem::message)
                .containsExactly("Casual leave can start at most 7 days in the past (on or after 2026-06-03).");
    }

    @Test
    void zeroDayAndOverLongRequestsAreRejected() {
        assertThat(check(casual(), MONDAY.minusDays(2), MONDAY.minusDays(1), LeaveSession.FULL_DAY,
                balance("5", true))).extracting(Problem::message)
                .containsExactly("The selected dates contain no working days.");
        assertThat(check(casual(), MONDAY, MONDAY.plusDays(3), LeaveSession.FULL_DAY, balance("9", true)))
                .extracting(Problem::message)
                .containsExactly("Casual leave can be taken for at most 3 working days at a time.");
        LeaveType unlimited = casual();
        unlimited.setMaxConsecutiveDays(null);
        assertThat(check(unlimited, MONDAY, MONDAY.plusDays(10), LeaveSession.FULL_DAY, balance("9", true)))
                .isEmpty();
    }

    @Test
    void balanceIsCheckedOnlyForCappedTypes() {
        assertThat(check(casual(), MONDAY, MONDAY.plusDays(2), LeaveSession.FULL_DAY, balance("2.5", true)))
                .containsExactly(new Problem(ErrorCode.INSUFFICIENT_BALANCE,
                        "You have 2.50 days of Casual leave available; this request needs 3.00."));
        assertThat(check(casual(), MONDAY, MONDAY.plusDays(2), LeaveSession.FULL_DAY, balance("0", false)))
                .isEmpty();
    }

    @Test
    void applicantProblemsUseTheirOwnCodes() {
        LeaveType inactive = casual();
        inactive.setActive(false);
        List<Problem> problems = SubmissionRules.check(new Facts(inactive, MONDAY, MONDAY, LeaveSession.FULL_DAY,
                TODAY, duration(MONDAY, MONDAY, LeaveSession.FULL_DAY), false, false, true, null));
        assertThat(problems).extracting(Problem::code).containsExactly(ErrorCode.BUSINESS_RULE,
                ErrorCode.BUSINESS_RULE, ErrorCode.NO_MANAGER, ErrorCode.LEAVE_OVERLAP);
        assertThat(problems).extracting(Problem::message).startsWith("Casual leave is no longer offered.",
                "Your employee record is inactive.");
        ApiException exception = problems.get(2).toException();
        assertThat(exception.code()).isEqualTo(ErrorCode.NO_MANAGER);
        assertThat(exception.getMessage()).isEqualTo(ErrorCode.NO_MANAGER.defaultMessage());
    }
}
