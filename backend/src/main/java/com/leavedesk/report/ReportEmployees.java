package com.leavedesk.report;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.employee.Employee;
import com.leavedesk.report.NativeSql.Clause;

import jakarta.persistence.EntityManager;

/**
 * The employees an attendance report covers, with schedule and department loaded, in name order. Active employees
 * employed during the period are always included; inactive ones only when they have attendance or approved leave in
 * it, so people who left long ago do not appear as absent.
 */
@Component
public class ReportEmployees {

    /** Attendance is derived per employee and date in memory; this bounds that work for one request. */
    static final int MAX_EMPLOYEE_DAYS = 400_000;

    private final NativeSql sql;
    private final EntityManager entityManager;

    public ReportEmployees(NativeSql sql, EntityManager entityManager) {
        this.sql = sql;
        this.entityManager = entityManager;
    }

    public List<Employee> load(ReportQuery query) {
        Clause clause = query.employees("e");
        Map<String, Object> params = new HashMap<>(clause.params());
        params.put("from", query.from());
        params.put("to", query.to());
        params.put("limit", ReportResult.Content.MAX_ROWS + 1);
        List<Long> ids = sql.rows("""
                SELECT e.id FROM employee e
                WHERE %s AND e.joining_date <= :to AND (e.exit_date IS NULL OR e.exit_date >= :from)
                  AND (e.status = 'ACTIVE'
                       OR EXISTS (SELECT 1 FROM attendance_record a
                                  WHERE a.employee_id = e.id AND a.work_date BETWEEN :from AND :to)
                       OR EXISTS (SELECT 1 FROM leave_request r
                                  WHERE r.employee_id = e.id AND r.status = 'APPROVED'
                                    AND r.start_date <= :to AND r.end_date >= :from))
                ORDER BY e.first_name, e.last_name, e.id
                LIMIT :limit""".formatted(clause.sql()), params, NativeSql.col("id", Long.class))
                .stream().map(row -> (Long) row[0]).toList();
        ReportResult.Content.requireRowLimit(ids.size());
        if ((long) ids.size() * query.days() > MAX_EMPLOYEE_DAYS) {
            throw new ApiException(ErrorCode.REPORT_TOO_LARGE,
                    "This report covers too many employee days. Choose a shorter period or a department.");
        }
        return ids.isEmpty() ? List.of() : fetch(ids);
    }

    /** One employee regardless of activity, for the individual report. */
    public Employee one(long employeeId) {
        return fetch(List.of(employeeId)).getFirst();
    }

    private List<Employee> fetch(List<Long> ids) {
        Map<Long, Integer> order = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            order.put(ids.get(i), i);
        }
        return entityManager.createQuery("""
                        select e from Employee e join fetch e.workSchedule join fetch e.department
                        where e.id in :ids""", Employee.class)
                .setParameter("ids", ids).getResultList().stream()
                .sorted(Comparator.comparing(employee -> order.get(employee.getId()))).toList();
    }
}
