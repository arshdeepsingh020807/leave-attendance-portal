package com.leavedesk.leave.request.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.HolidayType;
import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.leave.request.domain.LeaveDuration.ExcludedDate;
import com.leavedesk.schedule.WorkSchedule;

@Tag("REQ-LV-03")
class LeaveDurationTest {

    private static final WorkSchedule WEEKDAYS = schedule(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);
    private static final Holiday WEDNESDAY_HOLIDAY = new Holiday(MONDAY.plusDays(2), "Founders day",
            HolidayType.ORGANIZATIONAL, null);

    private static WorkSchedule schedule(Set<DayOfWeek> days) {
        return new WorkSchedule("Test", LocalTime.of(9, 0), LocalTime.of(17, 0), 15, 240, 480, days);
    }

    @Test
    void countsWorkingDaysAndListsWeekendsAsExcluded() {
        LeaveDuration duration = LeaveDuration.of(MONDAY, MONDAY.plusDays(7), LeaveSession.FULL_DAY, WEEKDAYS,
                Map.of());
        assertThat(duration.days()).isEqualByComparingTo("6").hasScaleOf(2);
        assertThat(duration.workingDates()).hasSize(6).startsWith(MONDAY).endsWith(MONDAY.plusDays(7));
        assertThat(duration.excludedDates()).containsExactly(
                new ExcludedDate(MONDAY.plusDays(5), DayKind.WEEKEND, null),
                new ExcludedDate(MONDAY.plusDays(6), DayKind.WEEKEND, null));
        assertThat(duration.isZero()).isFalse();
    }

    @Test
    void holidaysAreExcludedWithTheirName() {
        LeaveDuration duration = LeaveDuration.of(MONDAY, MONDAY.plusDays(4), LeaveSession.FULL_DAY, WEEKDAYS,
                Map.of(WEDNESDAY_HOLIDAY.getDate(), WEDNESDAY_HOLIDAY));
        assertThat(duration.days()).isEqualByComparingTo("4");
        assertThat(duration.workingDates()).doesNotContain(WEDNESDAY_HOLIDAY.getDate());
        assertThat(duration.excludedDates())
                .containsExactly(new ExcludedDate(WEDNESDAY_HOLIDAY.getDate(), DayKind.HOLIDAY, "Founders day"));
    }

    @Test
    void aHolidayOnAWeekendIsReportedAsAHoliday() {
        Holiday saturday = new Holiday(MONDAY.plusDays(5), "Festival", HolidayType.PUBLIC, null);
        LeaveDuration duration = LeaveDuration.of(MONDAY.plusDays(5), MONDAY.plusDays(5), LeaveSession.FULL_DAY,
                WEEKDAYS, Map.of(saturday.getDate(), saturday));
        assertThat(duration.excludedDates()).extracting(ExcludedDate::reason).containsExactly(DayKind.HOLIDAY);
        assertThat(duration.isZero()).isTrue();
    }

    @Test
    void halfDaysCountHalf() {
        assertThat(LeaveDuration.of(MONDAY, MONDAY, LeaveSession.FIRST_HALF, WEEKDAYS, Map.of()).days())
                .isEqualByComparingTo("0.5").hasScaleOf(2);
        assertThat(LeaveDuration.of(MONDAY, MONDAY, LeaveSession.SECOND_HALF, WEEKDAYS, Map.of()).days())
                .isEqualByComparingTo("0.5");
        assertThat(LeaveDuration.of(MONDAY, MONDAY, LeaveSession.FULL_DAY, WEEKDAYS, Map.of()).days())
                .isEqualByComparingTo("1");
    }

    @Test
    void halfDayOnAHolidayOrWeekendCostsNothing() {
        LeaveDuration onHoliday = LeaveDuration.of(WEDNESDAY_HOLIDAY.getDate(), WEDNESDAY_HOLIDAY.getDate(),
                LeaveSession.FIRST_HALF, WEEKDAYS, Map.of(WEDNESDAY_HOLIDAY.getDate(), WEDNESDAY_HOLIDAY));
        assertThat(onHoliday.days()).isEqualByComparingTo("0").hasScaleOf(2);
        assertThat(onHoliday.isZero()).isTrue();
        assertThat(LeaveDuration.of(MONDAY.minusDays(1), MONDAY.minusDays(1), LeaveSession.SECOND_HALF, WEEKDAYS,
                Map.of()).isZero()).isTrue();
    }

    @Test
    void aWeekendOnlyRangeHasZeroDays() {
        LeaveDuration duration = LeaveDuration.of(MONDAY.minusDays(2), MONDAY.minusDays(1), LeaveSession.FULL_DAY,
                WEEKDAYS, Map.of());
        assertThat(duration.isZero()).isTrue();
        assertThat(duration.workingDates()).isEmpty();
        assertThat(duration.excludedDates()).hasSize(2);
    }

    @Test
    void customWorkingDayMasksAreHonoured() {
        WorkSchedule sixDays = schedule(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.SATURDAY));
        WorkSchedule weekendShift = schedule(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY));
        LocalDate sunday = MONDAY.plusDays(6);
        assertThat(LeaveDuration.of(MONDAY, sunday, LeaveSession.FULL_DAY, sixDays, Map.of()).days())
                .isEqualByComparingTo("6");
        assertThat(LeaveDuration.of(MONDAY, sunday, LeaveSession.FULL_DAY, weekendShift, Map.of()).workingDates())
                .containsExactly(MONDAY.plusDays(5), sunday);
    }

    @Test
    void rangesAcrossTheYearEndArePricedDayByDay() {
        LeaveDuration duration = LeaveDuration.of(LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1),
                LeaveSession.FULL_DAY, WEEKDAYS, Map.of());
        assertThat(duration.days()).isEqualByComparingTo("2");
    }

    @Test
    void invalidRangesAreProgrammingErrors() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                LeaveDuration.of(MONDAY, MONDAY.minusDays(1), LeaveSession.FULL_DAY, WEEKDAYS, Map.of()));
        assertThatIllegalArgumentException().isThrownBy(() ->
                LeaveDuration.of(MONDAY, MONDAY.plusDays(1), LeaveSession.FIRST_HALF, WEEKDAYS, Map.of()));
    }
}
