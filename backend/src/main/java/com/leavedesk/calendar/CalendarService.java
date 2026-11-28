package com.leavedesk.calendar;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.HolidayType;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.leave.request.LeaveRequestRepository;
import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveSession;
import com.leavedesk.leave.request.domain.LeaveStatus;

/**
 * A month at a glance: working days, weekends (per the viewer's schedule), holidays, the viewer's attendance, and
 * pending or approved leave for the chosen scope. Every source is read with one bulk query; leave appears on the
 * dates that are working days for the person on leave.
 */
@Service
public class CalendarService {

    public enum Scope { ME, TEAM, ORG }

    public record HolidayRef(String name, HolidayType type) {
    }

    public record Attendance(String status, Instant checkIn, Instant checkOut) {
    }

    public record PersonRef(long id, String name) {
    }

    public record TypeRef(String code, String name, String color) {
    }

    public record LeaveEntry(long requestId, PersonRef employee, TypeRef leaveType, LeaveStatus status,
            LeaveSession session) {
    }

    public record Day(LocalDate date, DayKind kind, HolidayRef holiday, Attendance attendance,
            List<LeaveEntry> leaves) {
    }

    public record Month(String month, List<Day> days) {
    }

    private final EmployeeRepository employees;
    private final LeaveRequestRepository requests;
    private final WorkingCalendar calendar;
    private final JdbcClient jdbc;

    public CalendarService(EmployeeRepository employees, LeaveRequestRepository requests, WorkingCalendar calendar,
            JdbcClient jdbc) {
        this.employees = employees;
        this.requests = requests;
        this.calendar = calendar;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Month month(AuthenticatedUser user, YearMonth month, Scope scope, Long departmentId) {
        if (departmentId != null && scope != Scope.ORG) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "A department can only be chosen with scope=org.");
        }
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        Employee viewer = employees.findByUserId(user.userId()).orElseThrow(() -> ApiException.notFound("Employee"));
        Map<LocalDate, Holiday> holidays = calendar.holidaysBetween(from, to);
        Map<LocalDate, List<LeaveEntry>> leaves = leavesByDate(leaveInScope(user, scope, departmentId, from, to),
                holidays, from, to);
        Map<LocalDate, Attendance> attendance = scope == Scope.ME ? attendance(user.employeeId(), from, to) : Map.of();
        List<Day> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            Holiday holiday = holidays.get(date);
            days.add(new Day(date, WorkingCalendar.kindOf(viewer.getWorkSchedule(), date, holidays),
                    holiday == null ? null : new HolidayRef(holiday.getName(), holiday.getType()),
                    attendance.get(date), leaves.getOrDefault(date, List.of())));
        }
        return new Month(month.toString(), days);
    }

    private List<LeaveRequest> leaveInScope(AuthenticatedUser user, Scope scope, Long departmentId, LocalDate from,
            LocalDate to) {
        return switch (scope) {
            case ME -> requests.findOverlapping(List.of(user.employeeId()), LeaveStatus.ACTIVE, from, to);
            case TEAM -> {
                if (!user.has(Permission.TEAM_VIEW)) {
                    throw ApiException.forbidden();
                }
                List<Long> team = new ArrayList<>(employees.findDirectReportIds(user.employeeId()));
                team.add(user.employeeId());
                yield requests.findOverlapping(team, LeaveStatus.ACTIVE, from, to);
            }
            case ORG -> {
                if (!user.has(Permission.LEAVE_VIEW_ALL)) {
                    throw ApiException.forbidden();
                }
                yield requests.findOverlappingInOrganisation(LeaveStatus.ACTIVE, from, to, departmentId);
            }
        };
    }

    private static Map<LocalDate, List<LeaveEntry>> leavesByDate(List<LeaveRequest> found,
            Map<LocalDate, Holiday> holidays, LocalDate from, LocalDate to) {
        Map<LocalDate, List<LeaveEntry>> byDate = new HashMap<>();
        for (LeaveRequest request : found) {
            Employee employee = request.getEmployee();
            LeaveEntry entry = new LeaveEntry(request.getId(), new PersonRef(employee.getId(), employee.getFullName()),
                    new TypeRef(request.getLeaveType().getCode(), request.getLeaveType().getName(),
                            request.getLeaveType().getColor()), request.getStatus(), request.getSession());
            LocalDate last = request.getEndDate().isAfter(to) ? to : request.getEndDate();
            for (LocalDate date = request.getStartDate().isBefore(from) ? from : request.getStartDate();
                    !date.isAfter(last); date = date.plusDays(1)) {
                if (WorkingCalendar.kindOf(employee.getWorkSchedule(), date, holidays) == DayKind.WORKING) {
                    byDate.computeIfAbsent(date, d -> new ArrayList<>()).add(entry);
                }
            }
        }
        return byDate;
    }

    private Map<LocalDate, Attendance> attendance(long employeeId, LocalDate from, LocalDate to) {
        Map<LocalDate, Attendance> byDate = new HashMap<>();
        jdbc.sql("""
                        SELECT work_date, status, check_in_at, check_out_at FROM attendance_record
                        WHERE employee_id = ? AND work_date BETWEEN ? AND ?""")
                .params(employeeId, from, to)
                .query(rs -> {
                    OffsetDateTime out = rs.getObject("check_out_at", OffsetDateTime.class);
                    byDate.put(rs.getObject("work_date", LocalDate.class), new Attendance(rs.getString("status"),
                            rs.getObject("check_in_at", OffsetDateTime.class).toInstant(),
                            out == null ? null : out.toInstant()));
                });
        return byDate;
    }
}
