package com.leavedesk.attendance.correction.repo;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Organisation data the correction workflow reads: its time window and who may review. */
@Repository
public class CorrectionSettings {

    private final JdbcClient jdbc;

    public CorrectionSettings(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** How many days back an employee may ask for a correction. */
    public int windowDays() {
        return jdbc.sql("SELECT correction_window_days FROM org_setting WHERE id = 1").query(Integer.class).single();
    }

    /** Active users holding ATTENDANCE_MANAGE through any of their roles, except the given user. */
    public List<Long> reviewerUserIds(long exceptUserId) {
        return jdbc.sql("""
                        SELECT DISTINCT u.id FROM app_user u
                        JOIN user_role ur ON ur.user_id = u.id
                        JOIN role_permission rp ON rp.role_code = ur.role_code
                        WHERE rp.permission_code = 'ATTENDANCE_MANAGE' AND u.active AND u.id <> ?
                        ORDER BY u.id""")
                .param(exceptUserId).query(Long.class).list();
    }
}
