package com.leavedesk.leave.request;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Who can give the HR decision on a request: active HR users other than the applicant and the manager-stage
 * approver. When there is nobody, active administrators (other than those two) act as HR.
 */
@Component
public class ApproverDirectory {

    private static final String ELIGIBLE = """
            SELECT DISTINCT u.id FROM app_user u
            JOIN employee e ON e.user_id = u.id AND e.status = 'ACTIVE'
            JOIN user_role ur ON ur.user_id = u.id
            %s
            WHERE u.active AND %s AND u.id <> :applicant AND u.id <> COALESCE(CAST(:managerApprover AS bigint), -1)
            ORDER BY u.id""";

    private final JdbcClient jdbc;

    public ApproverDirectory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Long> hrUsers(long applicantUserId, Long managerApproverUserId) {
        return query(ELIGIBLE.formatted("JOIN role_permission rp ON rp.role_code = ur.role_code",
                "rp.permission_code = 'LEAVE_APPROVE_HR'"), applicantUserId, managerApproverUserId);
    }

    public List<Long> adminFallbackUsers(long applicantUserId, Long managerApproverUserId) {
        return query(ELIGIBLE.formatted("", "ur.role_code = 'ADMIN'"), applicantUserId, managerApproverUserId);
    }

    /** The users who should hear that a request awaits the HR decision. */
    public List<Long> hrStageReviewers(long applicantUserId, Long managerApproverUserId) {
        List<Long> hr = hrUsers(applicantUserId, managerApproverUserId);
        return hr.isEmpty() ? adminFallbackUsers(applicantUserId, managerApproverUserId) : hr;
    }

    private List<Long> query(String sql, long applicantUserId, Long managerApproverUserId) {
        return jdbc.sql(sql).param("applicant", applicantUserId).param("managerApprover", managerApproverUserId)
                .query(Long.class).list();
    }
}
