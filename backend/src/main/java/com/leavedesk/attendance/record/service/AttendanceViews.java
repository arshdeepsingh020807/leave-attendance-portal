package com.leavedesk.attendance.record.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.leavedesk.attendance.record.domain.ApprovedLeave;
import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceSource;
import com.leavedesk.attendance.record.domain.AttendanceSummary;
import com.leavedesk.attendance.record.domain.DayStatus;
import com.leavedesk.attendance.record.domain.RecordState;
import com.leavedesk.attendance.record.domain.TeamSummary;
import com.leavedesk.employee.Employee;
import com.leavedesk.holiday.WorkingCalendar.DayKind;

/** Response shapes of the attendance API. Times are offset date-times in the organisation's time zone. */
public final class AttendanceViews {

    private AttendanceViews() {
    }

    public record EmployeeRef(long id, String name) {
        public static EmployeeRef of(Employee employee) {
            return new EmployeeRef(employee.getId(), employee.getFullName());
        }
    }

    public record EmployeeBrief(long id, String name, String employeeCode, String department) {
        public static EmployeeBrief of(Employee employee) {
            return new EmployeeBrief(employee.getId(), employee.getFullName(), employee.getEmployeeCode(),
                    employee.getDepartment().getName());
        }
    }

    public record MemberRef(long id, String name, String employeeCode, String designation) {
        public static MemberRef of(Employee employee) {
            return new MemberRef(employee.getId(), employee.getFullName(), employee.getEmployeeCode(),
                    employee.getDesignation());
        }
    }

    public record RecordView(long id, LocalDate workDate, OffsetDateTime checkIn, OffsetDateTime checkOut,
            Integer workedMinutes, DayStatus status, boolean late, boolean earlyDeparture, AttendanceSource source,
            int version) {

        public static RecordView of(RecordState state, LocalDate today, ZoneId zone) {
            return new RecordView(state.id(), state.workDate(), offset(state.checkIn(), zone),
                    state.isOpen() ? null : offset(state.checkOut(), zone), state.workedMinutes(),
                    state.dayStatus(today), state.late(), state.earlyDeparture(), state.source(), state.version());
        }
    }

    /** One row of the HR attendance register. */
    public record AttendanceRow(long id, EmployeeBrief employee, LocalDate workDate, OffsetDateTime checkIn,
            OffsetDateTime checkOut, Integer workedMinutes, DayStatus status, boolean late, boolean earlyDeparture,
            AttendanceSource source, int version) {

        public static AttendanceRow of(Employee employee, RecordState state, LocalDate today, ZoneId zone) {
            RecordView view = RecordView.of(state, today, zone);
            return new AttendanceRow(view.id(), EmployeeBrief.of(employee), view.workDate(), view.checkIn(),
                    view.checkOut(), view.workedMinutes(), view.status(), view.late(), view.earlyDeparture(),
                    view.source(), view.version());
        }
    }

    public record TodayStatus(LocalDate workDate, DayKind dayKind, HolidayName holiday, ApprovedLeave leave,
            TodayRecord record, ScheduleView schedule, boolean canCheckIn, boolean canCheckOut,
            OffsetDateTime serverTime) {
    }

    public record HolidayName(String name) {
    }

    public record TodayRecord(OffsetDateTime checkIn, OffsetDateTime checkOut, Integer workedMinutes,
            DayStatus status, boolean late, boolean earlyDeparture) {
    }

    public record ScheduleView(@JsonFormat(pattern = "HH:mm") LocalTime startTime,
            @JsonFormat(pattern = "HH:mm") LocalTime endTime, int graceMinutes) {
    }

    /** An employee's attendance for an inclusive date range. */
    public record AttendanceHistory(LocalDate from, LocalDate to, EmployeeRef employee, List<AttendanceDay> days,
            AttendanceSummary summary) {
    }

    public record AttendanceMonth(String month, EmployeeRef employee, List<AttendanceDay> days,
            AttendanceSummary summary) {
    }

    public record TeamMember(MemberRef employee, DayStatus status, OffsetDateTime checkIn, OffsetDateTime checkOut,
            Integer workedMinutes, boolean late, ApprovedLeave leave) {

        public static TeamMember of(Employee employee, AttendanceDay day) {
            return new TeamMember(MemberRef.of(employee), day.status(), day.checkIn(), day.checkOut(),
                    day.workedMinutes(), day.late(), day.leave());
        }
    }

    public record TeamAttendance(LocalDate date, List<TeamMember> members, TeamSummary summary) {
    }

    static OffsetDateTime offset(Instant instant, ZoneId zone) {
        return instant.atZone(zone).toOffsetDateTime();
    }
}
