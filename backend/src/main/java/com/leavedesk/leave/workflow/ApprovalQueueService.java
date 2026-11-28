package com.leavedesk.leave.workflow;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.leave.request.LeaveRequestDtos.Item;
import com.leavedesk.leave.request.LeaveRequestRepository;
import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveStatus;
import com.leavedesk.user.Role;

/**
 * The requests the signed-in user can decide now, oldest first, each flagged with overlapping leave of the
 * applicant's teammates (same manager). The list is capped at {@value #LIMIT} items; {@code count} is the full total.
 */
@Service
public class ApprovalQueueService {

    static final int LIMIT = 100;

    /** Manager stage, HR stage, and HR stage for administrators when no eligible HR user exists. */
    private static final String QUEUE = """
            WITH manager_approver AS (
                SELECT DISTINCT ON (request_id) request_id, actor_id FROM leave_approval
                WHERE action = 'APPROVE' AND acting_role = 'MANAGER'
                ORDER BY request_id, created_at DESC, id DESC),
            hr_users AS (
                SELECT DISTINCT u.id FROM app_user u
                JOIN employee e ON e.user_id = u.id AND e.status = 'ACTIVE'
                JOIN user_role ur ON ur.user_id = u.id
                JOIN role_permission rp ON rp.role_code = ur.role_code AND rp.permission_code = 'LEAVE_APPROVE_HR'
                WHERE u.active),
            queue AS (
                SELECT r.id, r.submitted_at, CASE WHEN r.status = 'PENDING_MANAGER' THEN 'MANAGER' ELSE 'HR' END AS stage
                FROM leave_request r
                JOIN employee e ON e.id = r.employee_id
                LEFT JOIN manager_approver m ON m.request_id = r.id
                WHERE e.id <> :me AND (
                    (:manager AND r.status = 'PENDING_MANAGER' AND e.manager_id = :me)
                    OR (r.status = 'PENDING_HR' AND COALESCE(m.actor_id, -1) <> :myUser AND (:hr OR (:admin
                        AND NOT EXISTS (SELECT 1 FROM hr_users h
                                        WHERE h.id <> e.user_id AND h.id <> COALESCE(m.actor_id, -1)))))))
            SELECT id, stage, count(*) OVER () AS total FROM queue ORDER BY submitted_at, id LIMIT :limit""";

    private final LeaveRequestRepository requests;
    private final JdbcClient jdbc;

    public ApprovalQueueService(LeaveRequestRepository requests, JdbcClient jdbc) {
        this.requests = requests;
        this.jdbc = jdbc;
    }

    public enum Stage { MANAGER, HR }

    public record Overlap(String employeeName, LocalDate startDate, LocalDate endDate, LeaveStatus status) {
    }

    public record QueueItem(Item request, Stage stage, List<Overlap> overlaps) {
    }

    public record Queue(List<QueueItem> items, long count) {
    }

    @Transactional(readOnly = true)
    public Queue queue(AuthenticatedUser user) {
        Map<Long, Stage> stages = new LinkedHashMap<>();
        long[] total = {0};
        jdbc.sql(QUEUE)
                .param("me", user.employeeId()).param("myUser", user.userId())
                .param("manager", user.has(Permission.LEAVE_APPROVE_MANAGER))
                .param("hr", user.has(Permission.LEAVE_APPROVE_HR)).param("admin", user.hasRole(Role.ADMIN))
                .param("limit", LIMIT)
                .query(rs -> {
                    stages.put(rs.getLong("id"), Stage.valueOf(rs.getString("stage")));
                    total[0] = rs.getLong("total");
                });
        if (stages.isEmpty()) {
            return new Queue(List.of(), 0);
        }
        Map<Long, LeaveRequest> found = new HashMap<>();
        requests.findByIdIn(stages.keySet()).forEach(request -> found.put(request.getId(), request));
        List<LeaveRequest> ordered = stages.keySet().stream().map(found::get).toList();
        Map<Long, List<LeaveRequest>> teamLeave = teamLeave(ordered);
        List<QueueItem> items = new ArrayList<>();
        for (LeaveRequest request : ordered) {
            Long managerId = request.getEmployee().getManager() == null ? null
                    : request.getEmployee().getManager().getId();
            List<Overlap> overlaps = teamLeave.getOrDefault(managerId, List.of()).stream()
                    .filter(other -> !other.getEmployee().getId().equals(request.getEmployee().getId())
                            && !other.getStartDate().isAfter(request.getEndDate())
                            && !other.getEndDate().isBefore(request.getStartDate()))
                    .sorted(Comparator.comparing(LeaveRequest::getStartDate))
                    .map(other -> new Overlap(other.getEmployee().getFullName(), other.getStartDate(),
                            other.getEndDate(), other.getStatus()))
                    .toList();
            items.add(new QueueItem(Item.of(request), stages.get(request.getId()), overlaps));
        }
        return new Queue(items, total[0]);
    }

    /** Active leave of everyone reporting to the queue's managers within the queue's date span, in one query. */
    private Map<Long, List<LeaveRequest>> teamLeave(List<LeaveRequest> queue) {
        List<Long> managerIds = queue.stream().map(r -> r.getEmployee().getManager())
                .filter(Objects::nonNull).map(m -> m.getId()).distinct().toList();
        if (managerIds.isEmpty()) {
            return Map.of();
        }
        LocalDate from = queue.stream().map(LeaveRequest::getStartDate).min(LocalDate::compareTo).orElseThrow();
        LocalDate to = queue.stream().map(LeaveRequest::getEndDate).max(LocalDate::compareTo).orElseThrow();
        Map<Long, List<LeaveRequest>> byManager = new HashMap<>();
        for (LeaveRequest other : requests.findTeamLeave(managerIds, LeaveStatus.ACTIVE, from, to)) {
            byManager.computeIfAbsent(other.getEmployee().getManager().getId(), id -> new ArrayList<>()).add(other);
        }
        return byManager;
    }
}
