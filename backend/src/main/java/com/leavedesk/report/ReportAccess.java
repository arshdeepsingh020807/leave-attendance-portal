package com.leavedesk.report;

import static com.leavedesk.report.NativeSql.col;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.report.NativeSql.Clause;
import com.leavedesk.report.ReportScope.Kind;

/**
 * Decides whose data a report may show (REQ-RPT-12) and checks the requested employee, department and leave type
 * against it.
 */
@Component
public class ReportAccess {

    private final NativeSql sql;

    public ReportAccess(NativeSql sql) {
        this.sql = sql;
    }

    /** The names shown in the report's filter summary; null when the filter is not set. */
    public record Names(String employee, String department, String leaveType) {
    }

    /**
     * Organisation report access covers everyone, team access the manager and their direct reports, and plain
     * self-service only the caller, for the reports marked as self-service.
     */
    public ReportScope scope(AuthenticatedUser user, ReportType type) {
        if (user.has(Permission.REPORT_ORG)) {
            return new ReportScope(Kind.ORGANISATION, user.employeeId());
        }
        if (user.has(Permission.REPORT_TEAM)) {
            return new ReportScope(Kind.TEAM, user.employeeId());
        }
        if (user.has(Permission.SELF_SERVICE) && type.selfService()) {
            return new ReportScope(Kind.SELF, user.employeeId());
        }
        throw ApiException.forbidden();
    }

    public Names check(ReportScope scope, Long employeeId, Long departmentId, Long leaveTypeId) {
        String employee = employeeId == null ? null : inScope(scope, "Employee", """
                SELECT first_name || ' ' || last_name || ' (' || employee_code || ')' AS name
                FROM employee WHERE id = :id""", "e.id = :id", employeeId);
        String department = departmentId == null ? null : inScope(scope, "Department",
                "SELECT name FROM department WHERE id = :id", "e.department_id = :id", departmentId);
        String leaveType = leaveTypeId == null ? null : name("SELECT name FROM leave_type WHERE id = :id", leaveTypeId);
        if (leaveTypeId != null && leaveType == null) {
            throw ApiException.notFound("Leave type");
        }
        return new Names(employee, department, leaveType);
    }

    /**
     * Organisation-wide users get 404 for an unknown id. Everyone else gets 403 whether the id is unknown or outside
     * their scope, so they cannot probe which ids exist.
     */
    private String inScope(ReportScope scope, String what, String nameQuery, String condition, long id) {
        String name = name(nameQuery, id);
        if (scope.kind() == Kind.ORGANISATION) {
            if (name == null) {
                throw ApiException.notFound(what);
            }
            return name;
        }
        Clause clause = scope.clause("e").and(condition, "id", id);
        if (name == null || sql.count("SELECT count(*) AS n FROM employee e WHERE " + clause.sql(),
                new HashMap<>(clause.params())) == 0) {
            throw ApiException.forbidden();
        }
        return name;
    }

    private String name(String query, long id) {
        List<Object[]> rows = sql.rows(query, Map.of("id", id), col("name", String.class));
        return rows.isEmpty() ? null : (String) rows.getFirst()[0];
    }
}
