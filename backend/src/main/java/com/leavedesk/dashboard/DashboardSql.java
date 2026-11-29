package com.leavedesk.dashboard;

import static com.leavedesk.report.NativeSql.col;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.dashboard.DashboardViews.Away;
import com.leavedesk.dashboard.DashboardViews.Holiday;
import com.leavedesk.report.NativeSql;

/** Queries and conversions shared by more than one dashboard. */
@Component
public class DashboardSql {

    private final NativeSql sql;
    private final OrgTime time;

    public DashboardSql(NativeSql sql, OrgTime time) {
        this.sql = sql;
        this.time = time;
    }

    public List<Object[]> rows(String query, Map<String, ?> params, NativeSql.Col... columns) {
        return sql.rows(query, params, columns);
    }

    public OffsetDateTime offset(Object instant) {
        return instant == null ? null : ((Instant) instant).atZone(time.zone()).toOffsetDateTime();
    }

    public List<Holiday> upcomingHolidays(LocalDate from) {
        return rows("""
                        SELECT holiday_date, name, type FROM holiday WHERE holiday_date >= :from
                        ORDER BY holiday_date LIMIT 5""", Map.of("from", from),
                col("holiday_date", LocalDate.class), col("name", String.class), col("type", String.class))
                .stream().map(r -> new Holiday((LocalDate) r[0], (String) r[1], (String) r[2])).toList();
    }

    /**
     * Leave of a manager's active direct reports overlapping the inclusive window, ordered by start date.
     *
     * @param statuses SQL list of the request statuses to include
     */
    public List<Away> teamLeave(long managerId, LocalDate from, LocalDate to, String statuses) {
        return rows("""
                        SELECT r.id, e.id AS employee_id, e.first_name || ' ' || e.last_name AS name,
                               t.name AS type_name, r.status, r.start_date, r.end_date, r.session
                        FROM leave_request r JOIN employee e ON e.id = r.employee_id
                        JOIN leave_type t ON t.id = r.leave_type_id
                        WHERE e.manager_id = :managerId AND e.status = 'ACTIVE' AND r.status IN (%s)
                          AND r.start_date <= :to AND r.end_date >= :from
                        ORDER BY r.start_date, name, r.id""".formatted(statuses),
                Map.of("managerId", managerId, "from", from, "to", to),
                col("id", Long.class), col("employee_id", Long.class), col("name", String.class),
                col("type_name", String.class), col("status", String.class), col("start_date", LocalDate.class),
                col("end_date", LocalDate.class), col("session", String.class))
                .stream().map(r -> new Away((Long) r[0], (Long) r[1], (String) r[2], (String) r[3], (String) r[4],
                        (LocalDate) r[5], (LocalDate) r[6], (String) r[7])).toList();
    }

    public static int integer(Object value) {
        return ((Number) value).intValue();
    }

    public static BigDecimal days(Object value) {
        return ((BigDecimal) value).setScale(2);
    }
}
