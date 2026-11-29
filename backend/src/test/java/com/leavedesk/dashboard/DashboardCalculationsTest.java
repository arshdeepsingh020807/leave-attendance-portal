package com.leavedesk.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.attendance.record.domain.ApprovedLeave;
import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceSource;
import com.leavedesk.attendance.record.domain.AttendanceStatus;
import com.leavedesk.attendance.record.domain.LeaveSession;
import com.leavedesk.attendance.record.domain.RecordState;
import com.leavedesk.dashboard.DashboardViews.Away;
import com.leavedesk.dashboard.DashboardViews.DailyAttendance;
import com.leavedesk.dashboard.DashboardViews.MonthTrend;
import com.leavedesk.dashboard.DashboardViews.Overlap;
import com.leavedesk.dashboard.DashboardViews.Workforce;
import com.leavedesk.dashboard.Trends.Employment;
import com.leavedesk.holiday.WorkingCalendar.DayKind;

class DashboardCalculationsTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalDate D1 = LocalDate.of(2026, 12, 1);

    private static Away away(long employee, String name, int fromDay, int toDay) {
        return new Away(employee * 10 + fromDay, employee, name, "Casual leave", "APPROVED", D1.plusDays(fromDay - 1L),
                D1.plusDays(toDay - 1L), "FULL_DAY");
    }

    @Test
    @Tag("REQ-DASH-02")
    @Tag("REQ-WF-08")
    void overlapsGroupConsecutiveDatesWithTwoOrMoreAway() {
        Away asha = away(1, "Asha", 3, 7);
        Away ben = away(2, "Ben", 5, 9);
        Away chen = away(3, "Chen", 6, 6);
        Away dina = away(4, "Dina", 12, 12);
        Away ben2 = away(2, "Ben", 12, 12);
        Away eli = away(5, "Eli", 20, 22);

        List<Overlap> alerts = LeaveOverlaps.find(List.of(asha, ben, chen, dina, ben2, eli), D1, D1.plusDays(29));

        assertThat(alerts).containsExactly(
                new Overlap(D1.plusDays(4), D1.plusDays(6), 3, List.of(asha, ben, chen)),
                new Overlap(D1.plusDays(11), D1.plusDays(11), 2, List.of(ben2, dina)));
    }

    @Test
    @Tag("REQ-DASH-02")
    void oneMembersTwoRequestsAreNotAnOverlapAndTheWindowClipsAlerts() {
        Away morning = new Away(1, 1, "Asha", "Casual leave", "APPROVED", D1, D1, "FIRST_HALF");
        Away afternoon = new Away(2, 1, "Asha", "Sick leave", "PENDING_MANAGER", D1, D1, "SECOND_HALF");
        Away early = away(2, "Ben", 1, 3);
        Away late = away(3, "Chen", 2, 5);

        assertThat(LeaveOverlaps.find(List.of(morning, afternoon), D1, D1.plusDays(5))).isEmpty();
        assertThat(LeaveOverlaps.find(List.of(early, late), D1.plusDays(2), D1.plusDays(2)))
                .containsExactly(new Overlap(D1.plusDays(2), D1.plusDays(2), 2, List.of(early, late)));
        assertThat(LeaveOverlaps.find(List.of(early, late), D1, D1.plusDays(10)))
                .containsExactly(new Overlap(D1.plusDays(1), D1.plusDays(2), 2, List.of(early, late)));
        assertThat(LeaveOverlaps.find(List.of(), D1, D1)).isEmpty();
    }

    @Test
    @Tag("REQ-DASH-01")
    void monthlyTrendSplitsDaysByMonth() {
        LocalDate today = LocalDate.of(2026, 12, 2);
        List<AttendanceDay> days = List.of(
                worked(LocalDate.of(2026, 11, 30), today, "09:50", "18:30", true),
                worked(LocalDate.of(2026, 12, 1), today, "09:30", "18:00", false),
                derived(LocalDate.of(2026, 12, 2), today, DayKind.WORKING, null));

        List<MonthTrend> trend = Trends.months(days, YearMonth.of(2026, 10), YearMonth.of(2026, 12));

        assertThat(trend).containsExactly(new MonthTrend("2026-10", 0, 0, 0), new MonthTrend("2026-11", 1, 1, 520),
                new MonthTrend("2026-12", 1, 0, 510));
    }

    @Test
    @Tag("REQ-DASH-02")
    void dailyTrendRatesAttendedAgainstAttendedPlusAbsent() {
        LocalDate today = D1.plusDays(4);
        LocalDate sat = D1.plusDays(4);
        List<AttendanceDay> asha = List.of(worked(D1, today, "09:30", "18:30", false),
                derived(D1.plusDays(1), today, DayKind.WORKING, null),
                derived(D1.plusDays(2), today, DayKind.WORKING, new ApprovedLeave("Casual leave",
                        LeaveSession.FULL_DAY)),
                worked(D1.plusDays(3), today, "09:30", null, false),
                derived(sat, today, DayKind.WEEKEND, null));
        List<AttendanceDay> ben = List.of(worked(D1, today, "09:30", "18:30", false),
                worked(D1.plusDays(1), today, "09:30", "18:30", false),
                derived(D1.plusDays(2), today, DayKind.WORKING, null),
                derived(D1.plusDays(3), today, DayKind.WORKING, null),
                worked(sat, today, "10:00", "12:00", false));

        List<DailyAttendance> trend = Trends.daily(List.of(asha, ben), D1, sat);

        assertThat(trend).extracting(DailyAttendance::attended).containsExactly(2, 1, 0, 1, 0);
        assertThat(trend).extracting(DailyAttendance::absent).containsExactly(0, 1, 1, 1, 0);
        assertThat(trend).extracting(DailyAttendance::onLeave).containsExactly(0, 0, 1, 0, 0);
        assertThat(trend).extracting(day -> String.valueOf(day.rate()))
                .containsExactly("100.0", "50.0", "0.0", "50.0", "null");
        assertThat(Trends.daily(List.of(), D1, D1)).containsExactly(new DailyAttendance(D1, 0, 0, 0, null));
    }

    @Test
    @Tag("REQ-DASH-03")
    void workforceCountsHeadcountJoinersAndLeavers() {
        LocalDate today = LocalDate.of(2026, 11, 28);
        List<Employment> people = List.of(
                new Employment(LocalDate.of(2024, 1, 1), null),
                new Employment(LocalDate.of(2026, 9, 15), null),
                new Employment(LocalDate.of(2025, 5, 1), LocalDate.of(2026, 10, 31)),
                new Employment(LocalDate.of(2025, 5, 1), LocalDate.of(2026, 11, 3)),
                new Employment(LocalDate.of(2026, 11, 30), null));

        List<Workforce> trend = Trends.workforce(people, today, 3);

        assertThat(trend).containsExactly(new Workforce("2026-09", 4, 1, 0), new Workforce("2026-10", 4, 0, 1),
                new Workforce("2026-11", 2, 1, 1));
        assertThat(Trends.workforce(people, today, 12)).hasSize(12).first()
                .isEqualTo(new Workforce("2025-12", 3, 0, 0));
    }

    private static AttendanceDay worked(LocalDate date, LocalDate today, String in, String out, boolean late) {
        Instant checkIn = LocalDateTime.of(date, LocalTime.parse(in)).atZone(IST).toInstant();
        Instant checkOut = out == null ? null : LocalDateTime.of(date, LocalTime.parse(out)).atZone(IST).toInstant();
        Integer minutes = out == null ? null : (int) Duration.between(checkIn, checkOut).toMinutes();
        DayKind kind = date.getDayOfWeek().getValue() > 5 ? DayKind.WEEKEND : DayKind.WORKING;
        AttendanceStatus status = out == null ? null
                : kind == DayKind.WEEKEND ? AttendanceStatus.WORKED_HOLIDAY : AttendanceStatus.PRESENT;
        return AttendanceDay.derive(date, today, true, kind, null, null, new RecordState(1, date, checkIn, checkOut,
                minutes, status, late, false, AttendanceSource.SELF, 0), IST);
    }

    private static AttendanceDay derived(LocalDate date, LocalDate today, DayKind kind, ApprovedLeave leave) {
        return AttendanceDay.derive(date, today, true, kind, null, leave, null, IST);
    }
}
