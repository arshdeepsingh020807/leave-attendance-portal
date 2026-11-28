package com.leavedesk.search;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;

/** Global search across people and departments, limited to what the viewer may see (REQ-RBAC-07). */
@RestController
class SearchController {

    static final int MIN_LENGTH = 2;
    static final int MAX_LENGTH = 60;
    static final int EMPLOYEE_LIMIT = 8;
    static final int DEPARTMENT_LIMIT = 5;

    private final JdbcClient jdbc;

    SearchController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record EmployeeHit(long id, String name, String employeeCode, String designation, String department) {
    }

    record DepartmentHit(long id, String name, String code) {
    }

    record Results(List<EmployeeHit> employees, List<DepartmentHit> departments) {
    }

    @GetMapping("/api/search")
    Results search(@RequestParam(defaultValue = "") String q, @AuthenticationPrincipal AuthenticatedUser viewer) {
        String text = q.trim();
        if (text.length() < MIN_LENGTH || text.length() > MAX_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "Enter " + MIN_LENGTH + " to " + MAX_LENGTH + " characters to search.");
        }
        String pattern = LikePattern.contains(text);
        // Inactive people are hidden from everyone who cannot browse inactive records in the directory.
        String statusFilter = viewer.has(Permission.EMPLOYEE_VIEW_ALL) ? "" : "AND e.status = 'ACTIVE'";
        List<EmployeeHit> employees = jdbc.sql("""
                        SELECT e.id, e.first_name || ' ' || e.last_name AS name, e.employee_code, e.designation,
                               d.name AS department
                        FROM employee e JOIN department d ON d.id = e.department_id
                        WHERE (lower(e.first_name || ' ' || e.last_name) LIKE :q ESCAPE '\\'
                               OR lower(e.employee_code) LIKE :q ESCAPE '\\') %s
                        ORDER BY e.status, e.first_name, e.last_name, e.id LIMIT :limit""".formatted(statusFilter))
                .param("q", pattern).param("limit", EMPLOYEE_LIMIT)
                .query((rs, n) -> new EmployeeHit(rs.getLong("id"), rs.getString("name"), rs.getString("employee_code"),
                        rs.getString("designation"), rs.getString("department")))
                .list();
        List<DepartmentHit> departments = jdbc.sql("""
                        SELECT id, name, code FROM department
                        WHERE active AND (lower(name::text) LIKE :q ESCAPE '\\' OR lower(code) LIKE :q ESCAPE '\\')
                        ORDER BY name LIMIT :limit""")
                .param("q", pattern).param("limit", DEPARTMENT_LIMIT)
                .query((rs, n) -> new DepartmentHit(rs.getLong("id"), rs.getString("name"), rs.getString("code")))
                .list();
        return new Results(employees, departments);
    }
}
