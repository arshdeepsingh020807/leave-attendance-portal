package com.leavedesk.report;

import static com.leavedesk.report.NativeSql.col;
import static com.leavedesk.report.ReportResult.column;
import static com.leavedesk.report.ReportResult.number;
import static com.leavedesk.report.ReportResult.text;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.report.NativeSql.Clause;
import com.leavedesk.report.ReportResult.Column;
import com.leavedesk.report.ReportResult.ColumnType;
import com.leavedesk.report.ReportResult.Content;
import com.leavedesk.report.ReportResult.Metric;
import com.leavedesk.schedule.WorkSchedule;
import com.leavedesk.schedule.WorkScheduleRepository;

/** Reports over the leave tables (REQ-RPT-04, 05, 09), read with SQL, independent of the leave module's code. */
@Component
public class LeaveReports {

    private static final String EMPLOYEE_COLUMNS =
            "e.employee_code, e.first_name || ' ' || e.last_name AS employee_name, d.name AS department_name";
    private static final List<Column> EMPLOYEE = List.of(text("employeeCode", "Employee code"),
            text("employee", "Employee"), text("department", "Department"));

    private final NativeSql sql;
    private final WorkingCalendar calendar;
    private final WorkScheduleRepository schedules;
    private final OrgTime time;

    public LeaveReports(NativeSql sql, WorkingCalendar calendar, WorkScheduleRepository schedules, OrgTime time) {
        this.sql = sql;
        this.calendar = calendar;
        this.schedules = schedules;
        this.time = time;
    }

    public Content build(ReportQuery query) {
        return switch (query.type()) {
            case LEAVE_UTILISATION -> utilisation(query);
            case LEAVE_BALANCES -> balances(query);
            case APPROVAL_HISTORY -> approvals(query);
            default -> throw new IllegalArgumentException("Not a leave report: " + query.type());
        };
    }

    /** Approved and pending working days per employee and leave type, counting only the part inside the period. */
    private Content utilisation(ReportQuery query) {
        Clause where = filtered(query).and("r.start_date <= :to", "to", query.to())
                .and("r.end_date >= :from", "from", query.from());
        List<Object[]> requests = sql.rows("""
                        SELECT r.employee_id, %s, e.work_schedule_id, t.id AS type_id, t.name AS type_name,
                               r.start_date, r.end_date, r.days, r.status
                        FROM leave_request r JOIN employee e ON e.id = r.employee_id
                        JOIN department d ON d.id = e.department_id JOIN leave_type t ON t.id = r.leave_type_id
                        WHERE %s AND r.status IN ('APPROVED', 'PENDING_MANAGER', 'PENDING_HR')
                        ORDER BY e.first_name, e.last_name, e.id, t.sort_order, t.id""".formatted(EMPLOYEE_COLUMNS,
                        where.sql()), where.params(),
                col("employee_id", Long.class), col("employee_code", String.class),
                col("employee_name", String.class), col("department_name", String.class),
                col("work_schedule_id", Long.class), col("type_id", Long.class), col("type_name", String.class),
                col("start_date", LocalDate.class), col("end_date", LocalDate.class),
                col("days", BigDecimal.class), col("status", String.class));
        Map<Long, WorkSchedule> scheduleById = schedules.findAll().stream()
                .collect(Collectors.toMap(WorkSchedule::getId, Function.identity()));
        Map<LocalDate, Holiday> holidays = calendar.holidaysBetween(query.from(), query.to());
        Map<List<Long>, Object[]> totals = new LinkedHashMap<>();
        for (Object[] r : requests) {
            BigDecimal days = LeaveDays.inPeriod((LocalDate) r[7], (LocalDate) r[8], (BigDecimal) r[9],
                    query.from(), query.to(), scheduleById.get((Long) r[4]), holidays);
            Object[] total = totals.computeIfAbsent(List.of((Long) r[0], (Long) r[5]),
                    key -> new Object[] {r[1], r[2], r[3], r[6], ReportMath.days(BigDecimal.ZERO),
                            ReportMath.days(BigDecimal.ZERO)});
            int slot = "APPROVED".equals(r[10]) ? 4 : 5;
            total[slot] = ((BigDecimal) total[slot]).add(days);
        }
        List<List<Object>> rows = totals.values().stream()
                .filter(total -> ((BigDecimal) total[4]).signum() > 0 || ((BigDecimal) total[5]).signum() > 0)
                .map(total -> Arrays.asList(total)).toList();
        List<Column> columns = new ArrayList<>(EMPLOYEE);
        columns.addAll(List.of(text("leaveType", "Leave type"), number("approvedDays", "Approved days"),
                number("pendingDays", "Pending days")));
        return new Content(columns, rows, List.of(
                new Metric("Employees with leave", (int) totals.keySet().stream().map(List::getFirst).distinct()
                        .count()),
                new Metric("Approved days", total(rows, 4)), new Metric("Pending days", total(rows, 5))));
    }

    private Content balances(ReportQuery query) {
        Clause where = scoped(query).and("b.year = :year", "year", query.from().getYear());
        if (query.leaveTypeId() != null) {
            where = where.and("b.leave_type_id = :leaveTypeId", "leaveTypeId", query.leaveTypeId());
        }
        Map<String, Object> params = new HashMap<>(where.params());
        params.put("limit", Content.MAX_ROWS + 1);
        List<List<Object>> rows = sql.rows("""
                        SELECT %s, t.name AS type_name, b.capped, b.allocated, b.carried, b.adjusted, b.used, b.pending
                        FROM leave_balance b JOIN employee e ON e.id = b.employee_id
                        JOIN department d ON d.id = e.department_id JOIN leave_type t ON t.id = b.leave_type_id
                        WHERE %s ORDER BY e.first_name, e.last_name, e.id, t.sort_order, t.id
                        LIMIT :limit""".formatted(EMPLOYEE_COLUMNS, where.sql()), params,
                col("employee_code", String.class), col("employee_name", String.class),
                col("department_name", String.class), col("type_name", String.class), col("capped", Boolean.class),
                col("allocated", BigDecimal.class), col("carried", BigDecimal.class),
                col("adjusted", BigDecimal.class), col("used", BigDecimal.class), col("pending", BigDecimal.class))
                .stream().map(b -> {
                    BigDecimal available = ((BigDecimal) b[5]).add((BigDecimal) b[6]).add((BigDecimal) b[7])
                            .subtract((BigDecimal) b[8]).subtract((BigDecimal) b[9]);
                    return Arrays.<Object>asList(b[0], b[1], b[2], b[3], days(b[5]), days(b[6]), days(b[7]),
                            days(b[8]), days(b[9]), (Boolean) b[4] ? ReportMath.days(available) : null);
                }).toList();
        List<Column> columns = new ArrayList<>(EMPLOYEE);
        columns.addAll(List.of(text("leaveType", "Leave type"), number("allocated", "Allocated"),
                number("carried", "Carried forward"), number("adjusted", "Adjusted"), number("used", "Used"),
                number("pending", "Pending"), number("available", "Available")));
        return new Content(columns, rows, List.of(
                new Metric("Balances", rows.size()), new Metric("Allocated days", total(rows, 4)),
                new Metric("Used days", total(rows, 7)), new Metric("Pending days", total(rows, 8)),
                new Metric("Available days", total(rows, 9))));
    }

    /** Every workflow action recorded in the period (by the time it happened in the organisation's zone). */
    private Content approvals(ReportQuery query) {
        ZoneId zone = time.zone();
        Clause where = filtered(query)
                .and("a.created_at >= :start", "start", query.from().atStartOfDay(zone).toInstant())
                .and("a.created_at < :end", "end", query.to().plusDays(1).atStartOfDay(zone).toInstant());
        if (query.status() != null) {
            where = where.and("a.to_status = :status", "status", query.status());
        }
        Map<String, Object> params = new HashMap<>(where.params());
        params.put("limit", Content.MAX_ROWS + 1);
        List<List<Object>> rows = sql.rows("""
                        SELECT a.created_at, a.request_id, %s, t.name AS type_name, r.start_date, r.end_date,
                               r.session, a.action, a.acting_role,
                               COALESCE(ae.first_name || ' ' || ae.last_name, u.email, 'System') AS actor,
                               a.from_status, a.to_status, a.remarks
                        FROM leave_approval a JOIN leave_request r ON r.id = a.request_id
                        JOIN employee e ON e.id = r.employee_id JOIN department d ON d.id = e.department_id
                        JOIN leave_type t ON t.id = r.leave_type_id
                        LEFT JOIN app_user u ON u.id = a.actor_id LEFT JOIN employee ae ON ae.user_id = a.actor_id
                        WHERE %s ORDER BY a.created_at, a.id LIMIT :limit""".formatted(EMPLOYEE_COLUMNS,
                        where.sql()), params,
                col("created_at", Instant.class), col("request_id", Long.class), col("employee_code", String.class),
                col("employee_name", String.class), col("department_name", String.class),
                col("type_name", String.class), col("start_date", LocalDate.class), col("end_date", LocalDate.class),
                col("session", String.class), col("action", String.class), col("acting_role", String.class),
                col("actor", String.class), col("from_status", String.class), col("to_status", String.class),
                col("remarks", String.class))
                .stream().map(a -> Arrays.<Object>asList(((Instant) a[0]).atZone(zone).toLocalDateTime(), a[1], a[2],
                        a[3], a[4], a[5], dates((LocalDate) a[6], (LocalDate) a[7], (String) a[8]),
                        Labels.action((String) a[9]), Labels.role((String) a[10]), a[11],
                        Labels.leaveStatus((String) a[12]), Labels.leaveStatus((String) a[13]), a[14])).toList();
        List<Column> columns = new ArrayList<>(List.of(column("time", "Time", ColumnType.DATETIME),
                number("requestId", "Request")));
        columns.addAll(EMPLOYEE);
        columns.addAll(List.of(text("leaveType", "Leave type"), text("leaveDates", "Leave dates"),
                text("action", "Action"), text("actingRole", "Acting role"), text("actor", "Actor"),
                text("fromStatus", "From status"), text("toStatus", "To status"), text("remarks", "Remarks")));
        return new Content(columns, rows, List.of(
                new Metric("Actions", rows.size()),
                new Metric("Requests", (int) rows.stream().map(row -> row.get(1)).distinct().count()),
                new Metric("Approvals", count(rows, "Approved")), new Metric("Rejections", count(rows, "Rejected"))));
    }

    private static Clause scoped(ReportQuery query) {
        return query.employees("e");
    }

    private static Clause filtered(ReportQuery query) {
        Clause where = scoped(query);
        return query.leaveTypeId() == null ? where
                : where.and("r.leave_type_id = :leaveTypeId", "leaveTypeId", query.leaveTypeId());
    }

    private static String dates(LocalDate start, LocalDate end, String session) {
        if (!"FULL_DAY".equals(session)) {
            return start + " (" + Labels.session(session).toLowerCase() + ")";
        }
        return start.equals(end) ? start.toString() : start + " to " + end;
    }

    private static BigDecimal days(Object value) {
        return ReportMath.days((BigDecimal) value);
    }

    private static BigDecimal total(List<List<Object>> rows, int column) {
        return ReportMath.days(rows.stream().map(row -> (BigDecimal) row.get(column)).filter(v -> v != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static int count(List<List<Object>> rows, String action) {
        return (int) rows.stream().filter(row -> action.equals(row.get(7))).count();
    }
}
