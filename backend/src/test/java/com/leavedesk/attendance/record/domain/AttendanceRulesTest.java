package com.leavedesk.attendance.record.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.leavedesk.attendance.record.domain.AttendanceRules.Assessment;
import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.HolidayType;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.schedule.WorkSchedule;

@Tag("REQ-ATT-03")
class AttendanceRulesTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    /** Monday. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);
    private static final WorkSchedule GENERAL = schedule(LocalTime.of(9, 30), LocalTime.of(18, 30), 15, 240, 480,
            EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));

    private static WorkSchedule schedule(LocalTime start, LocalTime end, int grace, int half, int full,
            EnumSet<DayOfWeek> days) {
        return new WorkSchedule("Test", start, end, grace, half, full, days);
    }

    private static WorkDay working(LeaveSession leave) {
        return new WorkDay(MONDAY, DayKind.WORKING, leave, GENERAL, IST);
    }

    private static Instant ist(LocalDate date, String time) {
        return LocalDateTime.of(date, LocalTime.parse(time)).atZone(IST).toInstant();
    }

    @ParameterizedTest(name = "check-in {0} with no leave is late: {1}")
    @CsvSource({"08:00, false", "09:30, false", "09:45, false", "09:45:59, false", "09:46, true", "13:00, true"})
    void lateMeansAfterStartPlusGraceAtMinutePrecision(String time, boolean late) {
        assertThat(AttendanceRules.isLate(working(null), ist(MONDAY, time))).isEqualTo(late);
    }

    @Test
    void withoutGraceTheFirstMinuteAfterStartIsLate() {
        WorkSchedule strict = schedule(LocalTime.of(9, 0), LocalTime.of(17, 0), 0, 240, 480,
                EnumSet.allOf(DayOfWeek.class));
        WorkDay day = new WorkDay(MONDAY, DayKind.WORKING, null, strict, IST);
        assertThat(AttendanceRules.isLate(day, ist(MONDAY, "09:00:59"))).isFalse();
        assertThat(AttendanceRules.isLate(day, ist(MONDAY, "09:01"))).isTrue();
    }

    @ParameterizedTest(name = "check-in {0} with morning leave is late: {1}")
    @CsvSource({"09:50, false", "14:00, false", "14:15, false", "14:16, true"})
    void morningLeaveMeasuresLatenessFromTheAfternoonSession(String time, boolean late) {
        assertThat(AttendanceRules.isLate(working(LeaveSession.FIRST_HALF), ist(MONDAY, time))).isEqualTo(late);
    }

    @Test
    void afternoonLeaveKeepsTheNormalStart() {
        assertThat(AttendanceRules.isLate(working(LeaveSession.SECOND_HALF), ist(MONDAY, "09:45"))).isFalse();
        assertThat(AttendanceRules.isLate(working(LeaveSession.SECOND_HALF), ist(MONDAY, "09:46"))).isTrue();
    }

    @ParameterizedTest(name = "check-out {0} with no leave is early: {1}")
    @CsvSource({"12:00, true", "18:29, true", "18:29:59, true", "18:30, false", "18:30:30, false", "21:00, false"})
    void earlyDepartureMeansBeforeScheduleEnd(String time, boolean early) {
        assertThat(AttendanceRules.isEarlyDeparture(working(null), ist(MONDAY, time))).isEqualTo(early);
    }

    @ParameterizedTest(name = "check-out {0} with afternoon leave is early: {1}")
    @CsvSource({"13:59, true", "14:00, false", "18:30, false"})
    void afternoonLeaveEndsTheExpectedDayAtTheMidpoint(String time, boolean early) {
        assertThat(AttendanceRules.isEarlyDeparture(working(LeaveSession.SECOND_HALF), ist(MONDAY, time)))
                .isEqualTo(early);
    }

    @Test
    void morningLeaveKeepsTheNormalEnd() {
        assertThat(AttendanceRules.isEarlyDeparture(working(LeaveSession.FIRST_HALF), ist(MONDAY, "18:29"))).isTrue();
    }

    @Test
    void fullDayLeaveExpectsNoWorkSoNothingIsLateOrEarly() {
        WorkDay day = working(LeaveSession.FULL_DAY);
        assertThat(day.expectsWork()).isFalse();
        assertThat(AttendanceRules.isLate(day, ist(MONDAY, "15:00"))).isFalse();
        assertThat(AttendanceRules.isEarlyDeparture(day, ist(MONDAY, "15:01"))).isFalse();
        assertThat(AttendanceRules.status(day, 480)).isEqualTo(AttendanceStatus.PRESENT);
    }

    @ParameterizedTest(name = "{0} minutes on a full working day is {1}")
    @CsvSource({"0, SHORT_DAY", "239, SHORT_DAY", "240, HALF_DAY", "479, HALF_DAY", "480, PRESENT", "600, PRESENT"})
    void fullDayThresholds(int minutes, AttendanceStatus expected) {
        assertThat(AttendanceRules.status(working(null), minutes)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} minutes with {1} leave is {2}")
    @CsvSource({"119, FIRST_HALF, SHORT_DAY", "120, FIRST_HALF, HALF_DAY", "239, SECOND_HALF, HALF_DAY",
            "240, SECOND_HALF, PRESENT"})
    void halfDayLeaveHalvesTheThresholds(int minutes, LeaveSession leave, AttendanceStatus expected) {
        assertThat(AttendanceRules.status(working(leave), minutes)).isEqualTo(expected);
    }

    @Test
    void halvedOddThresholdsAreComparedExactly() {
        WorkSchedule odd = schedule(LocalTime.of(9, 0), LocalTime.of(18, 0), 15, 241, 481,
                EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
        WorkDay day = new WorkDay(MONDAY, DayKind.WORKING, LeaveSession.FIRST_HALF, odd, IST);
        // Half of 481 is 240.5, so 240 minutes is not yet a full (half) day but 241 is.
        assertThat(AttendanceRules.status(day, 240)).isEqualTo(AttendanceStatus.HALF_DAY);
        assertThat(AttendanceRules.status(day, 241)).isEqualTo(AttendanceStatus.PRESENT);
        assertThat(AttendanceRules.status(day, 120)).isEqualTo(AttendanceStatus.SHORT_DAY);
        assertThat(AttendanceRules.status(day, 121)).isEqualTo(AttendanceStatus.HALF_DAY);
    }

    @Test
    @Tag("REQ-ATT-11")
    void workOnAHolidayIsAWorkedHolidayAndNeverLateOrEarly() {
        WorkDay holiday = new WorkDay(MONDAY, DayKind.HOLIDAY, null, GENERAL, IST);
        Assessment result = AttendanceRules.assess(holiday, ist(MONDAY, "11:00"), ist(MONDAY, "12:00"));
        assertThat(result).isEqualTo(new Assessment(60, AttendanceStatus.WORKED_HOLIDAY, false, false));
        assertThat(AttendanceRules.status(holiday, 600)).isEqualTo(AttendanceStatus.WORKED_HOLIDAY);
    }

    @Test
    @Tag("REQ-ATT-11")
    void weekendsFollowTheSchedulesCustomWorkingDays() {
        WorkSchedule sixDays = schedule(LocalTime.of(9, 30), LocalTime.of(18, 30), 15, 240, 480,
                EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.SATURDAY));
        LocalDate saturday = LocalDate.of(2026, 11, 28);
        LocalDate sunday = saturday.plusDays(1);
        WorkDay sat = new WorkDay(saturday, WorkingCalendar.kindOf(sixDays, saturday, Map.of()), null, sixDays, IST);
        WorkDay sun = new WorkDay(sunday, WorkingCalendar.kindOf(sixDays, sunday, Map.of()), null, sixDays, IST);
        assertThat(AttendanceRules.assess(sat, ist(saturday, "10:00"), ist(saturday, "18:00")))
                .isEqualTo(new Assessment(480, AttendanceStatus.PRESENT, true, true));
        assertThat(AttendanceRules.assess(sun, ist(sunday, "10:00"), ist(sunday, "18:00")))
                .isEqualTo(new Assessment(480, AttendanceStatus.WORKED_HOLIDAY, false, false));
        WorkDay generalSaturday = new WorkDay(saturday, WorkingCalendar.kindOf(GENERAL, saturday,
                Map.of(saturday, new Holiday(saturday, "Unused", HolidayType.PUBLIC, null))), null, GENERAL, IST);
        assertThat(generalSaturday.kind()).isEqualTo(DayKind.HOLIDAY);
    }

    @Test
    void workedMinutesAreWholeMinutesRoundedDown() {
        assertThat(AttendanceRules.workedMinutes(ist(MONDAY, "09:30"), ist(MONDAY, "18:29:59"))).isEqualTo(539);
        assertThat(AttendanceRules.workedMinutes(ist(MONDAY, "09:30"), ist(MONDAY, "09:30:59"))).isZero();
    }

    @Test
    void assessCombinesEveryRule() {
        assertThat(AttendanceRules.assess(working(null), ist(MONDAY, "10:00"), ist(MONDAY, "14:00")))
                .isEqualTo(new Assessment(240, AttendanceStatus.HALF_DAY, true, true));
        assertThat(AttendanceRules.assess(working(null), ist(MONDAY, "09:00"), ist(MONDAY, "19:00")))
                .isEqualTo(new Assessment(600, AttendanceStatus.PRESENT, false, false));
    }

    @Test
    void midpointSplitsTheScheduleAndRoundsDown() {
        assertThat(working(null).midpoint()).isEqualTo(LocalTime.of(14, 0));
        WorkSchedule odd = schedule(LocalTime.of(9, 0), LocalTime.of(17, 59), 0, 240, 480,
                EnumSet.allOf(DayOfWeek.class));
        assertThat(new WorkDay(MONDAY, DayKind.WORKING, null, odd, IST).midpoint()).isEqualTo(LocalTime.of(13, 29));
    }

    @Test
    void graceThatCrossesMidnightStaysOnTheSameTimeline() {
        WorkSchedule late = schedule(LocalTime.of(23, 0), LocalTime.of(23, 59), 120, 30, 59,
                EnumSet.allOf(DayOfWeek.class));
        WorkDay day = new WorkDay(MONDAY, DayKind.WORKING, null, late, IST);
        assertThat(AttendanceRules.isLate(day, ist(MONDAY, "23:59"))).isFalse();
        assertThat(AttendanceRules.isLate(day, ist(MONDAY.plusDays(1), "01:00"))).isFalse();
        assertThat(AttendanceRules.isLate(day, ist(MONDAY.plusDays(1), "01:01"))).isTrue();
    }

    @Test
    @Tag("REQ-ATT-06")
    void lateArrivalFollowsWallClockTimeAcrossADaylightSavingChange() {
        // New York leaves daylight saving time on Sunday 1 November 2026 (UTC-4 → UTC-5).
        LocalDate friday = LocalDate.of(2026, 10, 30);
        LocalDate monday = LocalDate.of(2026, 11, 2);
        WorkDay before = new WorkDay(friday, DayKind.WORKING, null, GENERAL, NEW_YORK);
        WorkDay after = new WorkDay(monday, DayKind.WORKING, null, GENERAL, NEW_YORK);
        assertThat(AttendanceRules.isLate(before, Instant.parse("2026-10-30T13:45:00Z"))).isFalse();
        assertThat(AttendanceRules.isLate(before, Instant.parse("2026-10-30T13:46:00Z"))).isTrue();
        assertThat(AttendanceRules.isLate(after, Instant.parse("2026-11-02T14:45:00Z"))).isFalse();
        assertThat(AttendanceRules.isLate(after, Instant.parse("2026-11-02T14:46:00Z"))).isTrue();
        assertThat(AttendanceRules.isEarlyDeparture(after, Instant.parse("2026-11-02T23:29:00Z"))).isTrue();
        assertThat(AttendanceRules.isEarlyDeparture(after, Instant.parse("2026-11-02T23:30:00Z"))).isFalse();
    }
}
