package com.leavedesk.attendance.record.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.holiday.WorkingCalendar.DayKind;

@Tag("REQ-ATT-04")
class AttendanceSummaryTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 2);
    private static final ApprovedLeave FULL = new ApprovedLeave("Casual leave", LeaveSession.FULL_DAY);
    private static final ApprovedLeave HALF = new ApprovedLeave("Casual leave", LeaveSession.SECOND_HALF);

    private static AttendanceDay day(DayKind kind, DayStatus status, Integer worked, boolean late, boolean early,
            ApprovedLeave leave) {
        return new AttendanceDay(DATE, kind, status, null, null, worked, late, early, leave, null);
    }

    @Test
    void countsEveryCategory() {
        List<AttendanceDay> days = List.of(
                day(DayKind.WORKING, DayStatus.PRESENT, 500, true, false, null),
                day(DayKind.WORKING, DayStatus.PRESENT, 480, false, false, null),
                day(DayKind.WORKING, DayStatus.HALF_DAY, 300, true, true, HALF),
                day(DayKind.WORKING, DayStatus.SHORT_DAY, 100, false, true, null),
                day(DayKind.WEEKEND, DayStatus.WORKED_HOLIDAY, 120, false, false, null),
                day(DayKind.WORKING, DayStatus.MISSING_CHECKOUT, null, true, false, null),
                day(DayKind.WORKING, DayStatus.ABSENT, null, false, false, null),
                day(DayKind.WORKING, DayStatus.ABSENT, null, false, false, null),
                day(DayKind.WORKING, DayStatus.ON_LEAVE, null, false, false, FULL),
                day(DayKind.WORKING, DayStatus.HALF_DAY_LEAVE, null, false, false, HALF),
                day(DayKind.WEEKEND, DayStatus.WEEKEND, null, false, false, FULL),
                day(DayKind.HOLIDAY, DayStatus.HOLIDAY, null, false, false, FULL),
                day(DayKind.WORKING, DayStatus.NOT_JOINED, null, false, false, FULL),
                day(DayKind.WORKING, DayStatus.UPCOMING, null, false, false, null));

        AttendanceSummary summary = AttendanceSummary.of(days);

        assertThat(summary.workingDays()).isEqualTo(10);
        assertThat(summary.present()).isEqualTo(2);
        assertThat(summary.halfDays()).isEqualTo(1);
        assertThat(summary.shortDays()).isEqualTo(1);
        assertThat(summary.workedHolidays()).isEqualTo(1);
        assertThat(summary.absent()).isEqualTo(2);
        assertThat(summary.leaveDays()).isEqualByComparingTo(new BigDecimal("2.0"));
        assertThat(summary.leaveDays().scale()).isEqualTo(1);
        assertThat(summary.late()).isEqualTo(3);
        assertThat(summary.earlyDepartures()).isEqualTo(2);
        assertThat(summary.missingCheckouts()).isEqualTo(1);
        assertThat(summary.workedMinutes()).isEqualTo(1500);
        assertThat(summary.averageMinutesPerDay()).isEqualTo(300);
    }

    @Test
    void averageIsZeroWithoutClosedDays() {
        AttendanceSummary summary = AttendanceSummary.of(List.of(day(DayKind.WORKING, DayStatus.ABSENT, null,
                false, false, null)));
        assertThat(summary.averageMinutesPerDay()).isZero();
        assertThat(summary.workedMinutes()).isZero();
        assertThat(summary.leaveDays()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void averageRoundsDown() {
        AttendanceSummary summary = AttendanceSummary.of(List.of(
                day(DayKind.WORKING, DayStatus.PRESENT, 481, false, false, null),
                day(DayKind.WORKING, DayStatus.PRESENT, 480, false, false, null)));
        assertThat(summary.averageMinutesPerDay()).isEqualTo(480);
    }
}
