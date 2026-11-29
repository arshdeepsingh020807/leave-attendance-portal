package com.leavedesk.report;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.leavedesk.report.NativeSql.Clause;

/**
 * A validated report request: the inclusive period, the caller's scope and the optional filters.
 *
 * @param status a leave request status (approval history only), or null
 */
public record ReportQuery(ReportType type, LocalDate from, LocalDate to, ReportScope scope, Long employeeId,
        Long departmentId, Long leaveTypeId, String status) {

    public int days() {
        return Math.toIntExact(ChronoUnit.DAYS.between(from, to) + 1);
    }

    /** Scope plus the employee and department filters, as a condition on the employee table under {@code alias}. */
    public Clause employees(String alias) {
        Clause clause = scope.clause(alias);
        if (employeeId != null) {
            clause = clause.and(alias + ".id = :employeeId", "employeeId", employeeId);
        }
        if (departmentId != null) {
            clause = clause.and(alias + ".department_id = :departmentId", "departmentId", departmentId);
        }
        return clause;
    }
}
