package com.leavedesk.attendance.record.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.leavedesk.holiday.WorkingCalendar.DayKind;

@Tag("REQ-ATT-04")
class AttendanceDayTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);
    private static final ApprovedLeave FULL = new ApprovedLeave("Casual leave", LeaveSession.FULL_DAY);
    private static final ApprovedLeave MORNING = new ApprovedLeave("Sick leave", LeaveSession.FIRST_HALF);

    static RecordState record(LocalDate date, String in, String out, AttendanceStatus status) {
        Instant checkIn = Instant.parse(in);
        Instant checkOut = out == null ? null : Instant.parse(out);
        Integer worked = out == null ? null : AttendanceRules.workedMinutes(checkIn, checkOut);
        return new RecordState(7, date, checkIn, checkOut, worked, status, true, out != null, AttendanceSource.SELF,
                2);
    }

    private static AttendanceDay derive(LocalDate date, boolean employed, DayKind kind, ApprovedLeave leave,
            RecordState record) {
        return AttendanceDay.derive(date, TODAY, employed, kind, null, leave, record, IST);
    }

    @Test
    void aClosedRecordShowsItsStoredStatusAndTimesInTheOrganisationZone() {
        RecordState closed = record(TODAY.minusDays(1), "2026-11-24T04:00:00Z", "2026-11-24T12:30:00Z",
                AttendanceStatus.PRESENT);
        AttendanceDay day = AttendanceDay.derive(TODAY.minusDays(1), TODAY, true, DayKind.WORKING, null, MORNING,
                closed, IST);
        assertThat(day.status()).isEqualTo(DayStatus.PRESENT);
        assertThat(day.checkIn()).isEqualTo(OffsetDateTime.parse("2026-11-24T09:30:00+05:30"));
        assertThat(day.checkOut()).isEqualTo(OffsetDateTime.parse("2026-11-24T18:00:00+05:30"));
        assertThat(day.workedMinutes()).isEqualTo(510);
        assertThat(day.late()).isTrue();
        assertThat(day.earlyDeparture()).isTrue();
        assertThat(day.leave()).isEqualTo(MORNING);
    }

    @Test
    @Tag("REQ-ATT-05")
    void anOpenRecordIsMissingItsCheckOutOnAnyEarlierDate() {
        RecordState open = record(TODAY.minusDays(1), "2026-11-24T04:00:00Z", null, null);
        AttendanceDay day = derive(TODAY.minusDays(1), true, DayKind.WORKING, null, open);
        assertThat(day.status()).isEqualTo(DayStatus.MISSING_CHECKOUT);
        assertThat(day.checkOut()).isNull();
        assertThat(day.workedMinutes()).isNull();
        assertThat(day.earlyDeparture()).isFalse();
    }

    @Test
    void anOpenRecordTodayIsInProgress() {
        RecordState open = record(TODAY, "2026-11-25T04:00:00Z", null, null);
        assertThat(derive(TODAY, true, DayKind.WORKING, null, open).status()).isEqualTo(DayStatus.IN_PROGRESS);
    }

    @Test
    void aRecordWinsOverEveryDerivedStatus() {
        RecordState worked = record(TODAY.minusDays(3), "2026-11-22T04:00:00Z", "2026-11-22T06:00:00Z",
                AttendanceStatus.WORKED_HOLIDAY);
        assertThat(derive(TODAY.minusDays(3), false, DayKind.HOLIDAY, FULL, worked).status())
                .isEqualTo(DayStatus.WORKED_HOLIDAY);
    }

    @ParameterizedTest(name = "{0}, employed={1}, {2}, leave={3} → {4}")
    @CsvSource({
            "2026-11-20, false, HOLIDAY, FULL, NOT_JOINED",
            "2026-11-30, false, WORKING, NONE, NOT_JOINED",
            "2026-11-20, true, HOLIDAY, FULL, HOLIDAY",
            "2026-11-30, true, HOLIDAY, NONE, HOLIDAY",
            "2026-11-22, true, WEEKEND, FULL, WEEKEND",
            "2026-11-20, true, WORKING, FULL, ON_LEAVE",
            "2026-11-30, true, WORKING, FULL, ON_LEAVE",
            "2026-11-20, true, WORKING, MORNING, HALF_DAY_LEAVE",
            "2026-11-25, true, WORKING, MORNING, HALF_DAY_LEAVE",
            "2026-11-20, true, WORKING, NONE, ABSENT",
            "2026-11-24, true, WORKING, NONE, ABSENT",
            "2026-11-25, true, WORKING, NONE, NOT_CHECKED_IN",
            "2026-11-26, true, WORKING, NONE, UPCOMING"})
    void daysWithoutARecordAreDerived(LocalDate date, boolean employed, DayKind kind, String leave,
            DayStatus expected) {
        ApprovedLeave approved = switch (leave) {
            case "FULL" -> FULL;
            case "MORNING" -> MORNING;
            default -> null;
        };
        AttendanceDay day = derive(date, employed, kind, approved, null);
        assertThat(day.status()).isEqualTo(expected);
        assertThat(day.checkIn()).isNull();
        assertThat(day.late()).isFalse();
        assertThat(day.leave()).isEqualTo(approved);
    }

    @Test
    void holidayNameIsCarried() {
        AttendanceDay day = AttendanceDay.derive(TODAY, TODAY, true, DayKind.HOLIDAY, "Founders' Day", null, null,
                IST);
        assertThat(day.holiday()).isEqualTo("Founders' Day");
        assertThat(day.kind()).isEqualTo(DayKind.HOLIDAY);
        assertThat(day.date()).isEqualTo(TODAY);
    }

    @Test
    void onlyWorkingDaysInsideEmploymentAreWorkingDays() {
        assertThat(derive(TODAY, true, DayKind.WORKING, null, null).isWorkingDay()).isTrue();
        assertThat(derive(TODAY, false, DayKind.WORKING, null, null).isWorkingDay()).isFalse();
        assertThat(derive(TODAY, true, DayKind.WEEKEND, null, null).isWorkingDay()).isFalse();
    }
}
