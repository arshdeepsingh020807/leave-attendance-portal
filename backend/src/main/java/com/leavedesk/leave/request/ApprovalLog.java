package com.leavedesk.leave.request;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.leave.request.domain.ActingRole;
import com.leavedesk.leave.request.domain.LeaveAction;
import com.leavedesk.leave.request.domain.LeaveStatus;

/** The append-only history of every action taken on a leave request (the leave_approval table). */
@Repository
public class ApprovalLog {

    private final JdbcClient jdbc;
    private final OrgTime time;

    public ApprovalLog(JdbcClient jdbc, OrgTime time) {
        this.jdbc = jdbc;
        this.time = time;
    }

    /** @return the id of the new history entry */
    public long record(long requestId, Long actorUserId, ActingRole role, LeaveAction action, LeaveStatus from,
            LeaveStatus to, String remarks) {
        return jdbc.sql("""
                        INSERT INTO leave_approval (request_id, actor_id, acting_role, action, from_status, to_status,
                                                    remarks, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(requestId, actorUserId, role.name(), action.recordedAs(), from == null ? null : from.name(),
                        to.name(), remarks, time.now().atOffset(ZoneOffset.UTC))
                .query(Long.class).single();
    }

    public List<Entry> timeline(long requestId) {
        return jdbc.sql("""
                        SELECT a.action, a.acting_role, e.id AS actor_employee_id,
                               e.first_name || ' ' || e.last_name AS actor_name, a.from_status, a.to_status,
                               a.remarks, a.created_at
                        FROM leave_approval a LEFT JOIN employee e ON e.user_id = a.actor_id
                        WHERE a.request_id = ? ORDER BY a.created_at, a.id""")
                .param(requestId)
                .query((rs, n) -> new Entry(rs.getString("action"), ActingRole.valueOf(rs.getString("acting_role")),
                        rs.getObject("actor_employee_id", Long.class), rs.getString("actor_name"),
                        rs.getString("from_status") == null ? null : LeaveStatus.valueOf(rs.getString("from_status")),
                        LeaveStatus.valueOf(rs.getString("to_status")), rs.getString("remarks"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    /** The user who approved the request at the manager stage, if it got that far. */
    public Optional<Long> managerApproverUserId(long requestId) {
        return jdbc.sql("""
                        SELECT actor_id FROM leave_approval
                        WHERE request_id = ? AND action = 'APPROVE' AND acting_role = 'MANAGER'
                        ORDER BY created_at DESC, id DESC LIMIT 1""")
                .param(requestId).query(Long.class).optional();
    }

    public record Entry(String action, ActingRole actingRole, Long actorEmployeeId, String actorName,
            LeaveStatus fromStatus, LeaveStatus toStatus, String remarks, Instant at) {
    }
}
