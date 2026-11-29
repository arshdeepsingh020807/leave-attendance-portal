package com.leavedesk.dashboard;

import static com.leavedesk.dashboard.DashboardSql.days;
import static com.leavedesk.dashboard.DashboardSql.integer;
import static com.leavedesk.report.NativeSql.col;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceSummary;
import com.leavedesk.attendance.record.service.AttendanceHistoryService;
import com.leavedesk.attendance.record.service.AttendanceService;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.dashboard.DashboardViews.Balance;
import com.leavedesk.dashboard.DashboardViews.EmployeeDashboard;
import com.leavedesk.dashboard.DashboardViews.LeaveItem;
import com.leavedesk.dashboard.DashboardViews.MonthSummary;
import com.leavedesk.dashboard.DashboardViews.Notification;
import com.leavedesk.dashboard.DashboardViews.Pending;

/** The signed-in employee's own dashboard (REQ-DASH-01). */
@Service
public class EmployeeDashboardService {

    /** Months in the attendance trend, including the current one. */
    static final int TREND_MONTHS = 6;

    private final AttendanceService attendance;
    private final AttendanceHistoryService history;
    private final DashboardSql sql;
    private final OrgTime time;

    public EmployeeDashboardService(AttendanceService attendance, AttendanceHistoryService history, DashboardSql sql,
            OrgTime time) {
        this.attendance = attendance;
        this.history = history;
        this.sql = sql;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public EmployeeDashboard of(AuthenticatedUser user) {
        long employeeId = user.employeeId();
        LocalDate today = time.today();
        YearMonth current = YearMonth.from(today);
        YearMonth first = current.minusMonths(TREND_MONTHS - 1L);
        List<AttendanceDay> days = history.range(employeeId, first.atDay(1), current.atEndOfMonth()).days();
        AttendanceSummary month = AttendanceSummary.of(days.stream()
                .filter(day -> YearMonth.from(day.date()).equals(current)).toList());
        List<Notification> notifications = notifications(user.userId());
        Object[] counts = sql.rows("""
                        SELECT (SELECT count(*) FROM leave_request WHERE employee_id = :employeeId
                                  AND status IN ('PENDING_MANAGER', 'PENDING_HR')) AS requests,
                               (SELECT count(*) FROM attendance_correction WHERE employee_id = :employeeId
                                  AND status = 'PENDING') AS corrections,
                               (SELECT count(*) FROM notification WHERE user_id = :userId
                                  AND read_at IS NULL) AS unread""",
                Map.of("employeeId", employeeId, "userId", user.userId()),
                col("requests", Long.class), col("corrections", Long.class), col("unread", Long.class)).getFirst();
        return new EmployeeDashboard(attendance.today(employeeId), new MonthSummary(current.toString(), month),
                Trends.months(days, first, current), balances(employeeId, today.getYear()), recent(employeeId),
                sql.upcomingHolidays(today), notifications, integer(counts[2]),
                new Pending(integer(counts[0]), integer(counts[1])));
    }

    /** Only balances that exist; a leave type without a balance row for the year is left out, not shown as zero. */
    private List<Balance> balances(long employeeId, int year) {
        return sql.rows("""
                        SELECT t.id, t.code, t.name, t.color, b.capped, b.allocated, b.carried, b.adjusted, b.used,
                               b.pending
                        FROM leave_balance b JOIN leave_type t ON t.id = b.leave_type_id
                        WHERE b.employee_id = :employeeId AND b.year = :year
                        ORDER BY t.sort_order, t.id""", Map.of("employeeId", employeeId, "year", year),
                col("id", Long.class), col("code", String.class), col("name", String.class),
                col("color", String.class), col("capped", Boolean.class), col("allocated", BigDecimal.class),
                col("carried", BigDecimal.class), col("adjusted", BigDecimal.class), col("used", BigDecimal.class),
                col("pending", BigDecimal.class))
                .stream().map(r -> {
                    BigDecimal available = days(r[5]).add(days(r[6])).add(days(r[7])).subtract(days(r[8]))
                            .subtract(days(r[9]));
                    return new Balance((Long) r[0], (String) r[1], (String) r[2], (String) r[3], days(r[5]),
                            days(r[6]), days(r[7]), days(r[8]), days(r[9]), (Boolean) r[4] ? available : null);
                }).toList();
    }

    private List<LeaveItem> recent(long employeeId) {
        return sql.rows("""
                        SELECT r.id, t.name, t.color, r.start_date, r.end_date, r.session, r.days, r.status,
                               r.submitted_at
                        FROM leave_request r JOIN leave_type t ON t.id = r.leave_type_id
                        WHERE r.employee_id = :employeeId ORDER BY r.submitted_at DESC, r.id DESC LIMIT 5""",
                Map.of("employeeId", employeeId),
                col("id", Long.class), col("name", String.class), col("color", String.class),
                col("start_date", LocalDate.class), col("end_date", LocalDate.class), col("session", String.class),
                col("days", BigDecimal.class), col("status", String.class), col("submitted_at", Instant.class))
                .stream().map(r -> new LeaveItem((Long) r[0], (String) r[1], (String) r[2], (LocalDate) r[3],
                        (LocalDate) r[4], (String) r[5], days(r[6]), (String) r[7], sql.offset(r[8]))).toList();
    }

    private List<Notification> notifications(long userId) {
        return sql.rows("""
                        SELECT id, type, title, body, link, read_at IS NOT NULL AS is_read, created_at
                        FROM notification WHERE user_id = :userId ORDER BY created_at DESC, id DESC LIMIT 5""",
                Map.of("userId", userId),
                col("id", Long.class), col("type", String.class), col("title", String.class),
                col("body", String.class), col("link", String.class), col("is_read", Boolean.class),
                col("created_at", Instant.class))
                .stream().map(r -> new Notification((Long) r[0], (String) r[1], (String) r[2], (String) r[3],
                        (String) r[4], (Boolean) r[5], sql.offset(r[6]))).toList();
    }
}
