package com.leavedesk.attendance.record.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.TeamSummary;
import com.leavedesk.attendance.record.repo.AttendanceEmployeeRepository;
import com.leavedesk.attendance.record.service.AttendanceViews.TeamAttendance;
import com.leavedesk.attendance.record.service.AttendanceViews.TeamMember;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.employee.Employee;

/** Who is in, on leave or absent on one date, for a manager's direct reports or (for HR) a whole department. */
@Service
public class TeamAttendanceService {

    private final AttendanceEmployeeRepository employees;
    private final AttendanceFacts facts;
    private final OrgTime time;

    public TeamAttendanceService(AttendanceEmployeeRepository employees, AttendanceFacts facts, OrgTime time) {
        this.employees = employees;
        this.facts = facts;
        this.time = time;
    }

    /**
     * @param date the date to show, or null for today
     * @param departmentId a department to show instead of the caller's direct reports; needs ATTENDANCE_MANAGE
     */
    @Transactional(readOnly = true)
    public TeamAttendance team(AuthenticatedUser user, LocalDate date, Long departmentId) {
        if (departmentId != null && !user.has(Permission.ATTENDANCE_MANAGE)) {
            throw ApiException.forbidden();
        }
        List<Employee> members = departmentId == null ? employees.findActiveReports(user.employeeId())
                : employees.findActiveInDepartment(departmentId);
        LocalDate today = time.today();
        LocalDate day = date == null ? today : date;
        ZoneId zone = time.zone();
        AttendanceFacts.Range range = facts.load(members.stream().map(Employee::getId).toList(), day, day);
        List<AttendanceDay> days = members.stream().map(member -> range.day(member, day, today, zone)).toList();
        List<TeamMember> rows = IntStream.range(0, members.size())
                .mapToObj(i -> TeamMember.of(members.get(i), days.get(i))).toList();
        return new TeamAttendance(day, rows, TeamSummary.of(days));
    }
}
