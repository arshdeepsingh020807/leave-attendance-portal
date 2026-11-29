package com.leavedesk.dashboard;

import static com.leavedesk.dashboard.DashboardSql.days;
import static com.leavedesk.dashboard.DashboardSql.integer;
import static com.leavedesk.report.NativeSql.col;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.repo.AttendanceEmployeeRepository;
import com.leavedesk.attendance.record.service.AttendanceHistoryService;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceHistory;
import com.leavedesk.attendance.record.service.AttendanceViews.TeamAttendance;
import com.leavedesk.attendance.record.service.TeamAttendanceService;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.dashboard.DashboardViews.Activity;
import com.leavedesk.dashboard.DashboardViews.Away;
import com.leavedesk.dashboard.DashboardViews.ManagerDashboard;
import com.leavedesk.dashboard.DashboardViews.PendingApproval;
import com.leavedesk.dashboard.DashboardViews.PendingApprovals;
import com.leavedesk.employee.Employee;

/** A manager's view of their active direct reports (REQ-DASH-02). */
@Service
public class ManagerDashboardService {

    /** Days ahead, including today, checked for overlapping leave. */
    static final int OVERLAP_WINDOW_DAYS = 30;
    /** Days back, including today, in the attendance trend. */
    static final int TREND_DAYS = 30;

    private final TeamAttendanceService team;
    private final AttendanceEmployeeRepository employees;
    private final AttendanceHistoryService history;
    private final DashboardSql sql;
    private final OrgTime time;

    public ManagerDashboardService(TeamAttendanceService team, AttendanceEmployeeRepository employees,
            AttendanceHistoryService history, DashboardSql sql, OrgTime time) {
        this.team = team;
        this.employees = employees;
        this.history = history;
        this.sql = sql;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public ManagerDashboard of(AuthenticatedUser user) {
        long managerId = user.employeeId();
        LocalDate today = time.today();
        TeamAttendance now = team.team(user, today, null);
        List<Employee> reports = employees.findActiveReports(managerId);
        LocalDate trendFrom = today.minusDays(TREND_DAYS - 1L);
        List<AttendanceHistory> histories = history.range(reports, trendFrom, today);
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Away> week = sql.teamLeave(managerId, monday, monday.plusDays(6), "'APPROVED'");
        LocalDate windowEnd = today.plusDays(OVERLAP_WINDOW_DAYS - 1L);
        List<Away> upcoming = sql.teamLeave(managerId, today, windowEnd,
                "'APPROVED', 'PENDING_MANAGER', 'PENDING_HR'");
        return new ManagerDashboard(now.members().size(), now.summary(),
                week.stream().filter(away -> !away.startDate().isAfter(today) && !away.endDate().isBefore(today))
                        .toList(),
                week, pending(managerId), LeaveOverlaps.find(upcoming, today, windowEnd),
                Trends.daily(histories.stream().map(AttendanceHistory::days).toList(), trendFrom, today),
                activity(user.userId()));
    }

    /** Requests waiting for this manager, oldest first, with the total count in the same query. */
    private PendingApprovals pending(long managerId) {
        List<Object[]> rows = sql.rows("""
                        SELECT r.id, e.id AS employee_id, e.first_name || ' ' || e.last_name AS name,
                               t.name AS type_name, r.start_date, r.end_date, r.session, r.days, r.submitted_at,
                               count(*) OVER () AS total
                        FROM leave_request r JOIN employee e ON e.id = r.employee_id
                        JOIN leave_type t ON t.id = r.leave_type_id
                        WHERE r.status = 'PENDING_MANAGER' AND e.manager_id = :managerId
                        ORDER BY r.submitted_at, r.id LIMIT 5""", Map.of("managerId", managerId),
                col("id", Long.class), col("employee_id", Long.class), col("name", String.class),
                col("type_name", String.class), col("start_date", LocalDate.class), col("end_date", LocalDate.class),
                col("session", String.class), col("days", BigDecimal.class), col("submitted_at", Instant.class),
                col("total", Long.class));
        return new PendingApprovals(rows.isEmpty() ? 0 : integer(rows.getFirst()[9]), rows.stream()
                .map(r -> new PendingApproval((Long) r[0], (Long) r[1], (String) r[2], (String) r[3],
                        (LocalDate) r[4], (LocalDate) r[5], (String) r[6], days(r[7]), sql.offset(r[8])))
                .toList());
    }

    private List<Activity> activity(long userId) {
        return sql.rows("""
                        SELECT a.request_id, e.first_name || ' ' || e.last_name AS name, t.name AS type_name,
                               a.action, a.to_status, a.remarks, a.created_at
                        FROM leave_approval a JOIN leave_request r ON r.id = a.request_id
                        JOIN employee e ON e.id = r.employee_id JOIN leave_type t ON t.id = r.leave_type_id
                        WHERE a.actor_id = :userId AND e.user_id <> :userId
                        ORDER BY a.created_at DESC, a.id DESC LIMIT 5""", Map.of("userId", userId),
                col("request_id", Long.class), col("name", String.class), col("type_name", String.class),
                col("action", String.class), col("to_status", String.class), col("remarks", String.class),
                col("created_at", Instant.class))
                .stream().map(r -> new Activity((Long) r[0], (String) r[1], (String) r[2], (String) r[3],
                        (String) r[4], (String) r[5], sql.offset(r[6]))).toList();
    }
}
