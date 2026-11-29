package com.leavedesk.dashboard;

import static com.leavedesk.dashboard.DashboardSql.days;
import static com.leavedesk.dashboard.DashboardSql.integer;
import static com.leavedesk.report.NativeSql.col;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.DayStatus;
import com.leavedesk.attendance.record.domain.TeamSummary;
import com.leavedesk.attendance.record.service.AttendanceHistoryService;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceHistory;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.dashboard.DashboardViews.DepartmentToday;
import com.leavedesk.dashboard.DashboardViews.Exceptions;
import com.leavedesk.dashboard.DashboardViews.HrDashboard;
import com.leavedesk.dashboard.DashboardViews.StatusCount;
import com.leavedesk.dashboard.DashboardViews.TypeUsage;
import com.leavedesk.employee.Employee;

import jakarta.persistence.EntityManager;

/** Organisation-wide attendance, leave and workforce figures for HR (REQ-DASH-03). */
@Service
public class HrDashboardService {

    static final int WORKFORCE_MONTHS = 12;
    private static final List<String> STATUS_ORDER = List.of("PENDING_MANAGER", "PENDING_HR", "APPROVED",
            "REJECTED_BY_MANAGER", "REJECTED_BY_HR", "CANCELLED");

    private final AttendanceHistoryService history;
    private final EntityManager entityManager;
    private final DashboardSql sql;
    private final OrgTime time;

    public HrDashboardService(AttendanceHistoryService history, EntityManager entityManager, DashboardSql sql,
            OrgTime time) {
        this.history = history;
        this.entityManager = entityManager;
        this.sql = sql;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public HrDashboard of() {
        LocalDate today = time.today();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<Employee> active = entityManager.createQuery("""
                        select e from Employee e join fetch e.workSchedule join fetch e.department
                        where e.status = com.leavedesk.employee.EmployeeStatus.ACTIVE
                        order by e.firstName, e.lastName, e.id""", Employee.class).getResultList();
        List<AttendanceHistory> week = history.range(active, monday, today);
        List<AttendanceDay> todays = week.stream().map(h -> h.days().getLast()).toList();
        List<AttendanceDay> all = week.stream().flatMap(h -> h.days().stream()).toList();
        Object[] counts = sql.rows("""
                        SELECT (SELECT count(*) FROM leave_request WHERE status = 'PENDING_HR') AS hr,
                               (SELECT count(*) FROM attendance_correction WHERE status = 'PENDING') AS corrections,
                               (SELECT count(*) FROM attendance_record a JOIN employee e ON e.id = a.employee_id
                                WHERE a.check_out_at IS NULL AND a.work_date < :today
                                  AND e.status = 'ACTIVE') AS open_days""", Map.of("today", today),
                col("hr", Long.class), col("corrections", Long.class), col("open_days", Long.class)).getFirst();
        Exceptions exceptions = new Exceptions((int) todays.stream().filter(AttendanceDay::late).count(),
                (int) all.stream().filter(AttendanceDay::late).count(),
                (int) all.stream().filter(day -> day.status() == DayStatus.MISSING_CHECKOUT).count(),
                integer(counts[2]));
        return new HrDashboard(active.size(), TeamSummary.of(todays), integer(counts[0]), integer(counts[1]),
                exceptions, departments(active, todays), byType(today.getYear()), byStatus(YearMonth.from(today)),
                Trends.workforce(employment(), today, WORKFORCE_MONTHS), sql.upcomingHolidays(today));
    }

    /** Every active department, including those without active employees. */
    private List<DepartmentToday> departments(List<Employee> active, List<AttendanceDay> todays) {
        Map<Long, List<AttendanceDay>> byDepartment = new HashMap<>();
        IntStream.range(0, active.size()).forEach(i -> byDepartment.computeIfAbsent(
                active.get(i).getDepartment().getId(), id -> new ArrayList<>()).add(todays.get(i)));
        return sql.rows("SELECT id, name FROM department WHERE active ORDER BY name", Map.of(),
                        col("id", Long.class), col("name", String.class))
                .stream().map(r -> {
                    List<AttendanceDay> days = byDepartment.getOrDefault((Long) r[0], List.of());
                    return new DepartmentToday((Long) r[0], (String) r[1], days.size(), TeamSummary.of(days));
                }).toList();
    }

    /** Approved days per active leave type in the calendar year (requests never cross a year end). */
    private List<TypeUsage> byType(int year) {
        return sql.rows("""
                        SELECT t.id, t.code, t.name, t.color, COALESCE(sum(r.days), 0) AS approved
                        FROM leave_type t LEFT JOIN leave_request r ON r.leave_type_id = t.id
                             AND r.status = 'APPROVED' AND r.start_date BETWEEN :first AND :last
                        WHERE t.active GROUP BY t.id ORDER BY t.sort_order, t.id""",
                Map.of("first", LocalDate.of(year, 1, 1), "last", LocalDate.of(year, 12, 31)),
                col("id", Long.class), col("code", String.class), col("name", String.class),
                col("color", String.class), col("approved", BigDecimal.class))
                .stream().map(r -> new TypeUsage((Long) r[0], (String) r[1], (String) r[2], (String) r[3],
                        days(r[4]))).toList();
    }

    /** Requests touching the month, by current status; every status is listed, zeros included. */
    private List<StatusCount> byStatus(YearMonth month) {
        Map<String, Integer> counts = new HashMap<>();
        sql.rows("""
                        SELECT status, count(*) AS requests FROM leave_request
                        WHERE start_date <= :last AND end_date >= :first GROUP BY status""",
                Map.of("first", month.atDay(1), "last", month.atEndOfMonth()),
                col("status", String.class), col("requests", Long.class))
                .forEach(r -> counts.put((String) r[0], integer(r[1])));
        return STATUS_ORDER.stream().map(status -> new StatusCount(status, counts.getOrDefault(status, 0)))
                .toList();
    }

    private List<Trends.Employment> employment() {
        return sql.rows("SELECT joining_date, exit_date FROM employee", Map.of(),
                        col("joining_date", LocalDate.class), col("exit_date", LocalDate.class))
                .stream().map(r -> new Trends.Employment((LocalDate) r[0], (LocalDate) r[1])).toList();
    }
}
