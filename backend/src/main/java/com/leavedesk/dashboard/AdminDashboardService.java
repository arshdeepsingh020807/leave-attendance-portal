package com.leavedesk.dashboard;

import static com.leavedesk.dashboard.DashboardSql.integer;
import static com.leavedesk.report.NativeSql.col;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.dashboard.DashboardViews.Accounts;
import com.leavedesk.dashboard.DashboardViews.AdminDashboard;
import com.leavedesk.dashboard.DashboardViews.AuditItem;
import com.leavedesk.dashboard.DashboardViews.DepartmentItem;
import com.leavedesk.dashboard.DashboardViews.Departments;
import com.leavedesk.dashboard.DashboardViews.Ref;
import com.leavedesk.dashboard.DashboardViews.RoleCount;
import com.leavedesk.dashboard.DashboardViews.SignIns;

/** Accounts, roles, departments and recent administrative activity for administrators (REQ-DASH-04). */
@Service
public class AdminDashboardService {

    static final Duration SIGN_IN_WINDOW = Duration.ofDays(7);

    private final DashboardSql sql;
    private final OrgTime time;

    public AdminDashboardService(DashboardSql sql, OrgTime time) {
        this.sql = sql;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public AdminDashboard of() {
        Object[] counts = sql.rows("""
                        SELECT (SELECT count(*) FROM app_user WHERE active) AS active,
                               (SELECT count(*) FROM app_user WHERE NOT active) AS inactive,
                               (SELECT count(*) FROM audit_log WHERE action = 'LOGIN' AND category = 'AUTH'
                                  AND created_at >= :since) AS logins,
                               (SELECT count(*) FROM audit_log WHERE action = 'LOGIN_FAILED' AND category = 'AUTH'
                                  AND created_at >= :since) AS failures,
                               (SELECT count(*) FROM employee WHERE status = 'ACTIVE' AND manager_id IS NULL)
                                  AS unmanaged""", Map.of("since", time.now().minus(SIGN_IN_WINDOW)),
                col("active", Long.class), col("inactive", Long.class), col("logins", Long.class),
                col("failures", Long.class), col("unmanaged", Long.class)).getFirst();
        List<DepartmentItem> departments = departments();
        return new AdminDashboard(new Accounts(integer(counts[0]), integer(counts[1])), roles(),
                new Departments(departments.size(), (int) departments.stream().filter(d -> d.head() == null).count(),
                        departments),
                activity(), new SignIns(integer(counts[2]), integer(counts[3])), integer(counts[4]));
    }

    /** Active accounts per role; an account with several roles counts once for each. */
    private List<RoleCount> roles() {
        return sql.rows("""
                        SELECT r.code, r.name, count(u.id) AS users FROM role r
                        LEFT JOIN user_role ur ON ur.role_code = r.code
                        LEFT JOIN app_user u ON u.id = ur.user_id AND u.active
                        GROUP BY r.code, r.name, r.rank ORDER BY r.rank""", Map.of(),
                col("code", String.class), col("name", String.class), col("users", Long.class))
                .stream().map(r -> new RoleCount((String) r[0], (String) r[1], integer(r[2]))).toList();
    }

    /** Active departments with their active head count and head. */
    private List<DepartmentItem> departments() {
        return sql.rows("""
                        SELECT d.id, d.code, d.name, h.id AS head_id, h.first_name || ' ' || h.last_name AS head_name,
                               (SELECT count(*) FROM employee e WHERE e.department_id = d.id AND e.status = 'ACTIVE')
                                   AS headcount
                        FROM department d LEFT JOIN employee h ON h.id = d.head_employee_id
                        WHERE d.active ORDER BY d.name""", Map.of(),
                col("id", Long.class), col("code", String.class), col("name", String.class),
                col("head_id", Long.class), col("head_name", String.class), col("headcount", Long.class))
                .stream().map(r -> new DepartmentItem((Long) r[0], (String) r[1], (String) r[2], integer(r[5]),
                        r[3] == null ? null : new Ref((Long) r[3], (String) r[4]))).toList();
    }

    private List<AuditItem> activity() {
        return sql.rows("""
                        SELECT id, category, action, actor_label, summary, created_at FROM audit_log
                        WHERE category IN ('USER', 'ORGANIZATION', 'SETTINGS')
                        ORDER BY created_at DESC, id DESC LIMIT 10""", Map.of(),
                col("id", Long.class), col("category", String.class), col("action", String.class),
                col("actor_label", String.class), col("summary", String.class), col("created_at", Instant.class))
                .stream().map(r -> new AuditItem((Long) r[0], (String) r[1], (String) r[2], (String) r[3],
                        (String) r[4], sql.offset(r[5]))).toList();
    }
}
