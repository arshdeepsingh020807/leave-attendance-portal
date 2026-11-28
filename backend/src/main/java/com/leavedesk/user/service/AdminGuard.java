package com.leavedesk.user.service;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

/** Rules that keep the organisation administrable and its reporting lines intact (REQ-RBAC-06). */
@Component
public class AdminGuard {

    private final JdbcClient jdbc;

    public AdminGuard(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Fails unless an active administrator other than {@code userId} remains. The administrators' rows are locked
     * first, so two concurrent changes cannot each remove "the other" last administrator.
     */
    public void requireAnotherActiveAdmin(long userId) {
        List<Long> admins = jdbc.sql("""
                        SELECT u.id FROM app_user u JOIN user_role r ON r.user_id = u.id
                        WHERE r.role_code = 'ADMIN' AND u.active ORDER BY u.id FOR UPDATE OF u""")
                .query(Long.class).list();
        if (admins.stream().noneMatch(id -> id != userId)) {
            throw new ApiException(ErrorCode.LAST_ADMIN);
        }
    }

    /** Fails with the names of the employee's active direct reports, if there are any. */
    public void requireNoActiveDirectReports(long employeeId) {
        List<String> reports = jdbc.sql("""
                        SELECT first_name || ' ' || last_name FROM employee
                        WHERE manager_id = ? AND status = 'ACTIVE' ORDER BY first_name, last_name""")
                .param(employeeId).query(String.class).list();
        if (!reports.isEmpty()) {
            throw new ApiException(ErrorCode.HAS_DIRECT_REPORTS, ErrorCode.HAS_DIRECT_REPORTS.defaultMessage(),
                    Map.of("directReports", reports));
        }
    }
}
