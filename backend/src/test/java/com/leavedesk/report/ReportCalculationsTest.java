package com.leavedesk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.attendance.record.domain.ApprovedLeave;
import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceSource;
import com.leavedesk.attendance.record.domain.AttendanceStatus;
import com.leavedesk.attendance.record.domain.DayStatus;
import com.leavedesk.attendance.record.domain.LeaveSession;
import com.leavedesk.attendance.record.domain.RecordState;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.HolidayType;
import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.report.NativeSql.Clause;
import com.leavedesk.report.ReportScope.Kind;
import com.leavedesk.schedule.WorkSchedule;

/** The pure calculations behind the reports, with fixed dates (2 Nov 2026 is a Monday). */
class ReportCalculationsTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalDate MON = LocalDate.of(2026, 11, 2);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 28);
    private static final WorkSchedule SCHEDULE = new WorkSchedule("General", LocalTime.of(9, 30),
            LocalTime.of(18, 30), 15, 240, 480, EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));

    @Test
    @Tag("REQ-RPT-08")
    void hoursAndAveragesRoundHalfUp() {
        assertThat(ReportMath.hours(2378)).isEqualByComparingTo("39.63").hasToString("39.63");
        assertThat(ReportMath.hours(3)).hasToString("0.05");
        assertThat(ReportMath.hours(0)).hasToString("0.00");
        assertThat(ReportMath.averageHours(3134, 6)).hasToString("8.71");
        assertThat(ReportMath.averageHours(90, 1)).hasToString("1.50");
        assertThat(ReportMath.averageHours(500, 0)).hasToString("0.00");
        assertThat(ReportMath.percent(22, 27)).hasToString("81.5");
        assertThat(ReportMath.percent(1, 8)).hasToString("12.5");
        assertThat(ReportMath.percent(0, 5)).hasToString("0.0");
        assertThat(ReportMath.percent(3, 0)).isNull();
        assertThat(ReportMath.average(101, 4)).hasToString("25.3");
        assertThat(ReportMath.average(10, 0)).isNull();
        assertThat(ReportMath.days(new BigDecimal("0.5"))).hasToString("0.50");
    }

    @Test
    @Tag("REQ-RPT-04")
    @Tag("REQ-LV-03")
    void leaveInsideThePeriodKeepsItsStoredDays() {
        assertThat(days(MON, MON.plusDays(4), "3.5", MON, MON.plusDays(4))).hasToString("3.50");
        assertThat(days(MON.plusDays(1), MON.plusDays(1), "0.5", MON, MON.plusDays(4))).hasToString("0.50");
        assertThat(days(MON, MON, "1", MON, MON)).hasToString("1.00");
    }

    @Test
    @Tag("REQ-RPT-04")
    @Tag("REQ-LV-03")
    void leaveCrossingThePeriodCountsWorkingDaysInside() {
        LocalDate thu = MON.plusDays(3);
        LocalDate nextTue = MON.plusDays(8);
        // Thu–next Tue (5 working days) seen from Mon–Fri: Thu, Fri.
        assertThat(days(thu, nextTue, "5", MON, MON.plusDays(4))).hasToString("2.00");
        // Seen from Sat onwards: Mon, Tue.
        assertThat(days(thu, nextTue, "5", MON.plusDays(5), MON.plusDays(13))).hasToString("2.00");
        // Seen from the weekend alone: nothing.
        assertThat(days(thu, nextTue, "5", MON.plusDays(5), MON.plusDays(6))).hasToString("0.00");
        // A holiday on the Friday is not a leave day.
        Map<LocalDate, Holiday> holiday = Map.of(MON.plusDays(4),
                new Holiday(MON.plusDays(4), "Founders' Day", HolidayType.PUBLIC, null));
        assertThat(LeaveDays.inPeriod(thu, nextTue, new BigDecimal("4"), MON, MON.plusDays(4), SCHEDULE, holiday))
                .hasToString("1.00");
        // Starting before and ending after the period.
        assertThat(days(MON.minusDays(7), MON.plusDays(14), "16", MON, MON.plusDays(6))).hasToString("5.00");
        assertThat(days(MON.minusDays(3), MON, "1", MON, MON.plusDays(4))).hasToString("1.00");
        assertThat(days(MON.plusDays(4), MON.plusDays(7), "2", MON, MON.plusDays(4))).hasToString("1.00");
    }

    private static BigDecimal days(LocalDate start, LocalDate end, String stored, LocalDate from, LocalDate to) {
        return LeaveDays.inPeriod(start, end, new BigDecimal(stored), from, to, SCHEDULE, Map.of());
    }

    @Test
    @Tag("REQ-RPT-03")
    @Tag("REQ-RPT-06")
    @Tag("REQ-RPT-08")
    void figuresSeparateAttendedClosedAndShortDays() {
        List<AttendanceDay> days = List.of(
                recorded(MON, DayKind.WORKING, "09:30", "18:30", AttendanceStatus.PRESENT, false, null),
                recorded(MON.plusDays(1), DayKind.WORKING, "09:30", "13:30", AttendanceStatus.HALF_DAY, false, null),
                recorded(MON.plusDays(2), DayKind.WORKING, "09:30", "11:00", AttendanceStatus.SHORT_DAY, false, null),
                recorded(MON.plusDays(3), DayKind.WORKING, "10:00", null, null, true, null),
                derived(MON.plusDays(4), DayKind.WORKING, null),
                recorded(MON.plusDays(5), DayKind.WEEKEND, "10:00", "12:00", AttendanceStatus.WORKED_HOLIDAY, false,
                        null),
                derived(MON.plusDays(6), DayKind.WEEKEND, null),
                derived(MON.plusDays(7), DayKind.WORKING, new ApprovedLeave("Casual leave", LeaveSession.FULL_DAY)),
                derived(MON.plusDays(8), DayKind.WORKING,
                        new ApprovedLeave("Casual leave", LeaveSession.SECOND_HALF)));

        AttendanceFigures figures = AttendanceFigures.of(days);

        assertThat(figures.attended()).isEqualTo(4);
        assertThat(figures.closedDays()).isEqualTo(4);
        assertThat(figures.belowFullDay()).isEqualTo(2);
        assertThat(figures.summary().absent()).isEqualTo(1);
        assertThat(figures.attendanceRate()).hasToString("80.0");
        assertThat(figures.absenceRate()).hasToString("20.0");
        assertThat(figures.workedHours()).hasToString("16.50");
        assertThat(figures.averageHours()).hasToString("4.13");
        assertThat(figures.leaveDays()).hasToString("1.50");
    }

    @Test
    @Tag("REQ-RPT-06")
    void ratesAreEmptyWhenNothingWasExpected() {
        AttendanceFigures figures = AttendanceFigures.of(List.of(derived(MON.plusDays(5), DayKind.WEEKEND, null)));

        assertThat(figures.attendanceRate()).isNull();
        assertThat(figures.absenceRate()).isNull();
        assertThat(figures.averageHours()).hasToString("0.00");
    }

    @Test
    @Tag("REQ-RPT-07")
    void lateMinutesCountFromTheScheduledStart() {
        AttendanceDay late = recorded(MON, DayKind.WORKING, "09:52", "18:30", AttendanceStatus.PRESENT, true, null);
        AttendanceDay seconds = recorded(MON, DayKind.WORKING, "09:46:59", null, null, true, null);
        AttendanceDay afternoon = recorded(MON, DayKind.WORKING, "14:20", "18:30", AttendanceStatus.PRESENT, true,
                new ApprovedLeave("Casual leave", LeaveSession.FIRST_HALF));

        assertThat(AttendanceFigures.minutesAfterStart(late, SCHEDULE, IST)).isEqualTo(22);
        assertThat(AttendanceFigures.minutesAfterStart(seconds, SCHEDULE, IST)).isEqualTo(16);
        assertThat(AttendanceFigures.scheduledStart(late, SCHEDULE, IST)).isEqualTo(LocalTime.of(9, 30));
        assertThat(AttendanceFigures.scheduledStart(afternoon, SCHEDULE, IST)).isEqualTo(LocalTime.of(14, 0));
        assertThat(AttendanceFigures.minutesAfterStart(afternoon, SCHEDULE, IST)).isEqualTo(20);
    }

    @Test
    void cellsFormatEveryValueTheSameWay() {
        assertThat(Cells.text(null)).isEmpty();
        assertThat(Cells.text(new BigDecimal("1E+1"))).isEqualTo("10");
        assertThat(Cells.text(LocalDateTime.of(2026, 1, 2, 3, 4))).isEqualTo("2026-01-02 03:04");
        assertThat(Cells.text(12)).isEqualTo("12");
        assertThat(Cells.json(12)).isEqualTo(12);
        assertThat(Cells.json(new BigDecimal("1.50"))).isEqualTo(new BigDecimal("1.50"));
        assertThat(Cells.json(null)).isNull();
        assertThat(Cells.json(LocalTime.of(7, 0))).isEqualTo("07:00");
        assertThat(Cells.LONG_DATE.format(MON)).isEqualTo("2 Nov 2026");
    }

    @Test
    void labelsAreEnglishAndFallBackToTheCode() {
        assertThat(Labels.leaveStatus("PENDING_HR")).isEqualTo("Pending HR");
        assertThat(Labels.leaveStatus(null)).isNull();
        assertThat(Labels.action("CURTAIL")).isEqualTo("Curtailed");
        assertThat(Labels.role("ADMIN_AS_HR")).isEqualTo("Administrator as HR");
        assertThat(Labels.role("AUDITOR")).isEqualTo("AUDITOR");
        assertThat(Labels.leave(null)).isNull();
        assertThat(Labels.leave(new ApprovedLeave("Sick leave", LeaveSession.FULL_DAY))).isEqualTo("Sick leave");
        assertThat(Labels.leave(new ApprovedLeave("Sick leave", LeaveSession.SECOND_HALF)))
                .isEqualTo("Sick leave (second half)");
        for (DayStatus status : DayStatus.values()) {
            assertThat(Labels.day(status)).isNotBlank().doesNotContain("_");
        }
        assertThat(Labels.day(DayStatus.NOT_JOINED)).isEqualTo("Not employed");
    }

    @Test
    @Tag("REQ-RPT-12")
    void scopesBecomeEmployeeConditions() {
        assertThat(new ReportScope(Kind.ORGANISATION, 5).clause("e")).isEqualTo(Clause.TRUE);
        assertThat(new ReportScope(Kind.TEAM, 5).clause("e"))
                .isEqualTo(new Clause("(e.id = :viewerId OR e.manager_id = :viewerId)", Map.of("viewerId", 5L)));
        assertThat(new ReportScope(Kind.SELF, 5).clause("x")).isEqualTo(Clause.of("x.id = :viewerId", "viewerId", 5L));
        ReportQuery query = new ReportQuery(ReportType.WORKING_HOURS, MON, MON.plusDays(9),
                new ReportScope(Kind.SELF, 5), 5L, 7L, null, null);
        Clause clause = query.employees("e");
        assertThat(clause.sql())
                .isEqualTo("e.id = :viewerId AND e.id = :employeeId AND e.department_id = :departmentId");
        assertThat(clause.params()).containsOnly(Map.entry("viewerId", 5L), Map.entry("employeeId", 5L),
                Map.entry("departmentId", 7L));
        assertThat(query.days()).isEqualTo(10);
    }

    @Test
    void reportTypesKnowTheirKeysAndFilters() {
        assertThat(ReportType.fromKey("late-arrivals")).isEqualTo(ReportType.LATE_ARRIVALS);
        assertThat(ReportType.LATE_ARRIVALS.title()).isEqualTo("Late arrivals report");
        assertThat(Kind.TEAM.label()).isEqualTo("Me and my direct reports");
        assertThatThrownBy(() -> ReportType.fromKey("LATE_ARRIVALS")).isInstanceOf(ApiException.class);
        assertThat(ReportType.LEAVE_BALANCES.accepts(ReportType.Filter.YEAR)).isTrue();
        assertThat(ReportType.LEAVE_BALANCES.accepts(ReportType.Filter.PERIOD)).isFalse();
        assertThat(ReportType.APPROVAL_HISTORY.filters()).hasSize(5);
        assertThat(Arrays.stream(ReportType.values()).filter(ReportType::selfService))
                .containsExactly(ReportType.MONTHLY_ATTENDANCE, ReportType.EMPLOYEE_ATTENDANCE,
                        ReportType.LEAVE_UTILISATION, ReportType.LEAVE_BALANCES, ReportType.WORKING_HOURS);
    }

    @Test
    void reportsBeyondTheRowLimitAreRefused() {
        List<List<Object>> rows = new ArrayList<>(Collections.nCopies(ReportResult.Content.MAX_ROWS,
                List.<Object>of("x")));
        List<ReportResult.Column> columns = List.of(ReportResult.text("x", "X"));

        assertThat(new ReportResult.Content(columns, rows, List.of()).rows()).hasSize(20_000);
        rows.add(List.of("x"));
        assertThatThrownBy(() -> new ReportResult.Content(columns, rows, List.of()))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.code()).isEqualTo(ErrorCode.REPORT_TOO_LARGE);
                    assertThat(ex.getMessage()).isEqualTo(
                            "This report would have more than 20,000 rows. Narrow the dates or filters.");
                });
    }

    @Test
    void filenamesNameThePeriod() {
        assertThat(ReportController.filename(result(ReportType.WORKING_HOURS, MON.withDayOfMonth(1),
                MON.withDayOfMonth(30)), "csv")).isEqualTo("leavedesk-working-hours-2026-11.csv");
        assertThat(ReportController.filename(result(ReportType.WORKING_HOURS, MON.withDayOfMonth(1),
                MON.withDayOfMonth(29)), "csv")).isEqualTo("leavedesk-working-hours-2026-11-01_2026-11-29.csv");
        assertThat(ReportController.filename(result(ReportType.WORKING_HOURS, MON, MON.plusMonths(1)), "pdf"))
                .isEqualTo("leavedesk-working-hours-2026-11-02_2026-12-02.pdf");
        assertThat(ReportController.filename(result(ReportType.LEAVE_BALANCES, LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 12, 31)), "pdf")).isEqualTo("leavedesk-leave-balances-2026.pdf");
    }

    private static ReportResult result(ReportType type, LocalDate from, LocalDate to) {
        return new ReportResult(type, from, to, type.title(), null, null, null, List.of(), List.of(), List.of(),
                List.of());
    }

    private static AttendanceDay recorded(LocalDate date, DayKind kind, String in, String out,
            AttendanceStatus status, boolean late, ApprovedLeave leave) {
        Instant checkIn = instant(date, in);
        Instant checkOut = out == null ? null : instant(date, out);
        Integer worked = out == null ? null : (int) Duration.between(checkIn, checkOut).toMinutes();
        RecordState state = new RecordState(1, date, checkIn, checkOut, worked, status, late, false,
                AttendanceSource.SELF, 0);
        return AttendanceDay.derive(date, TODAY, true, kind, null, leave, state, IST);
    }

    private static AttendanceDay derived(LocalDate date, DayKind kind, ApprovedLeave leave) {
        return AttendanceDay.derive(date, TODAY, true, kind, null, leave, null, IST);
    }

    private static Instant instant(LocalDate date, String time) {
        return LocalDateTime.of(date, LocalTime.parse(time)).atZone(IST).toInstant();
    }
}
