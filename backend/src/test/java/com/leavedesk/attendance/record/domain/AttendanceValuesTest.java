package com.leavedesk.attendance.record.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.holiday.WorkingCalendar.DayKind;

/** Small value types: leave merging, derived-status groups, team head counts and audit snapshots. */
class AttendanceValuesTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 2);

    @Test
    void morningAndAfternoonLeaveOnOneDateCoverTheWholeDay() {
        ApprovedLeave morning = new ApprovedLeave("Casual leave", LeaveSession.FIRST_HALF);
        ApprovedLeave afternoon = new ApprovedLeave("Sick leave", LeaveSession.SECOND_HALF);
        assertThat(morning.combine(afternoon)).isEqualTo(new ApprovedLeave("Casual leave", LeaveSession.FULL_DAY));
        assertThat(morning.combine(morning)).isSameAs(morning);
        assertThat(morning.isFullDay()).isFalse();
        assertThat(morning.combine(afternoon).isFullDay()).isTrue();
        assertThat(LeaveSession.FULL_DAY.isHalfDay()).isFalse();
        assertThat(LeaveSession.SECOND_HALF.isHalfDay()).isTrue();
    }

    @Test
    void statusGroups() {
        EnumSet<DayStatus> attended = EnumSet.of(DayStatus.PRESENT, DayStatus.HALF_DAY, DayStatus.SHORT_DAY,
                DayStatus.WORKED_HOLIDAY, DayStatus.MISSING_CHECKOUT, DayStatus.IN_PROGRESS);
        for (DayStatus status : DayStatus.values()) {
            assertThat(status.isAttended()).as(status.name()).isEqualTo(attended.contains(status));
            assertThat(status.isLeave()).as(status.name())
                    .isEqualTo(status == DayStatus.ON_LEAVE || status == DayStatus.HALF_DAY_LEAVE);
        }
        Arrays.stream(AttendanceStatus.values())
                .forEach(stored -> assertThat(DayStatus.of(stored).name()).isEqualTo(stored.name()));
    }

    @Test
    @Tag("REQ-ATT-08")
    void teamSummaryCountsEachGroup() {
        List<AttendanceDay> days = List.of(
                day(DayStatus.PRESENT, true), day(DayStatus.IN_PROGRESS, true), day(DayStatus.MISSING_CHECKOUT, false),
                day(DayStatus.ON_LEAVE, false), day(DayStatus.HALF_DAY_LEAVE, false), day(DayStatus.ABSENT, false),
                day(DayStatus.NOT_CHECKED_IN, false), day(DayStatus.NOT_CHECKED_IN, false),
                day(DayStatus.UPCOMING, false));
        assertThat(TeamSummary.of(days)).isEqualTo(new TeamSummary(3, 2, 1, 2, 2));
    }

    private static AttendanceDay day(DayStatus status, boolean late) {
        return new AttendanceDay(DATE, DayKind.WORKING, status, null, null, null, late, false, null, null);
    }

    @Test
    void applyingAnAssessmentClosesTheRecord() {
        AttendanceRecord record = new AttendanceRecord();
        Instant in = Instant.parse("2026-11-02T04:00:00Z");
        Instant out = Instant.parse("2026-11-02T12:00:00Z");
        record.apply(in, out, new AttendanceRules.Assessment(480, AttendanceStatus.PRESENT, true, false),
                AttendanceSource.HR, out);
        assertThat(record.getCheckIn()).isEqualTo(in);
        assertThat(record.getCheckOut()).isEqualTo(out);
    }

    @Test
    @Tag("REQ-AUD-01")
    void auditSnapshotUsesTheOrganisationZone() {
        RecordState closed = AttendanceDayTest.record(DATE, "2026-11-02T04:00:00Z", "2026-11-02T12:30:00Z",
                AttendanceStatus.PRESENT);
        Map<String, Object> data = closed.auditData(ZoneId.of("Asia/Kolkata"));
        assertThat(data).containsEntry("workDate", "2026-11-02")
                .containsEntry("checkIn", "2026-11-02T09:30+05:30")
                .containsEntry("checkOut", "2026-11-02T18:00+05:30")
                .containsEntry("workedMinutes", 510)
                .containsEntry("status", "PRESENT")
                .containsEntry("late", true)
                .containsEntry("earlyDeparture", true)
                .containsEntry("source", "SELF");
        RecordState open = AttendanceDayTest.record(DATE, "2026-11-02T04:00:00Z", null, null);
        assertThat(open.auditData(ZoneId.of("Asia/Kolkata")))
                .containsEntry("checkOut", null).containsEntry("status", null).containsEntry("workedMinutes", null);
    }
}
