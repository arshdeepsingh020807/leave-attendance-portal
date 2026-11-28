package com.leavedesk.user.service;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.audit.AuditSnapshot;
import com.leavedesk.auth.ResetTokens;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.security.SecurityProperties;
import com.leavedesk.common.security.SessionRevoker;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeEvents;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.employee.EmployeeStatus;
import com.leavedesk.search.LikePattern;
import com.leavedesk.search.PagedSql;
import com.leavedesk.user.Role;
import com.leavedesk.user.UserAccount;
import com.leavedesk.user.UserAccountRepository;
import com.leavedesk.user.api.UserSummary;

/** User accounts: listing, role assignment, activation and admin-issued reset links (REQ-RBAC-06, REQ-AUTH-10). */
@Service
public class UserAdminService {

    private static final String SELECT = """
            SELECT u.id AS user_id, e.id AS employee_id, u.email, e.first_name || ' ' || e.last_name AS name,
                   e.employee_code, d.name AS department, u.active, u.last_login_at,
                   ARRAY(SELECT ur.role_code FROM user_role ur JOIN role r ON r.code = ur.role_code
                         WHERE ur.user_id = u.id ORDER BY r.rank) AS roles""";
    private static final String FROM =
            "FROM app_user u JOIN employee e ON e.user_id = u.id JOIN department d ON d.id = e.department_id";
    private static final Map<String, String> SORTS = Map.of(
            "name", "lower(e.first_name || ' ' || e.last_name)",
            "email", "u.email",
            "code", "e.employee_code",
            "department", "d.name",
            "lastLoginAt", "u.last_login_at");

    private final UserAccountRepository users;
    private final EmployeeRepository employees;
    private final AdminGuard guard;
    private final ResetTokens tokens;
    private final SessionRevoker sessions;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final OrgTime time;
    private final JdbcClient jdbc;
    private final SecurityProperties properties;

    public UserAdminService(UserAccountRepository users, EmployeeRepository employees, AdminGuard guard,
            ResetTokens tokens, SessionRevoker sessions, AuditService audit, ApplicationEventPublisher events,
            OrgTime time, JdbcClient jdbc, SecurityProperties properties) {
        this.users = users;
        this.employees = employees;
        this.guard = guard;
        this.tokens = tokens;
        this.sessions = sessions;
        this.audit = audit;
        this.events = events;
        this.time = time;
        this.jdbc = jdbc;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> list(String q, Role role, Boolean active, PageQuery page) {
        PagedSql query = new PagedSql(SELECT, FROM, "u.id");
        if (q != null && !q.isBlank()) {
            query.where("""
                    (lower(e.first_name || ' ' || e.last_name) LIKE :q ESCAPE '\\'
                     OR lower(u.email::text) LIKE :q ESCAPE '\\' OR lower(e.employee_code) LIKE :q ESCAPE '\\')""",
                    "q", LikePattern.contains(q));
        }
        if (role != null) {
            query.where("EXISTS (SELECT 1 FROM user_role ur WHERE ur.user_id = u.id AND ur.role_code = :role)",
                    "role", role.name());
        }
        if (active != null) {
            query.where("u.active = :active", "active", active);
        }
        return query.fetch(jdbc, page.toPageable(SORTS, Sort.by(SORTS.get("name"))), UserAdminService::toSummary);
    }

    /** EMPLOYEE is always kept. The user's sessions end, so new permissions apply from their next sign-in. */
    @Transactional
    public UserSummary assignRoles(long userId, Set<Role> requested) {
        UserAccount user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        Set<Role> before = EnumSet.copyOf(user.getRoles());
        Set<Role> after = EnumSet.of(Role.EMPLOYEE);
        after.addAll(requested);
        if (before.equals(after)) {
            return summary(userId);
        }
        if (before.contains(Role.ADMIN) && !after.contains(Role.ADMIN) && user.isActive()) {
            guard.requireAnotherActiveAdmin(userId);
        }
        if (before.contains(Role.MANAGER) && !after.contains(Role.MANAGER)) {
            guard.requireNoActiveDirectReports(employeeOf(userId).getId());
        }
        user.setRoles(after);
        users.saveAndFlush(user);
        audit.record(AuditCategory.USER, "ROLES_CHANGED", "USER", userId, "Changed roles of " + user.getEmail(),
                Map.of("roles", before), Map.of("roles", after));
        sessions.revokeAll(userId);
        return summary(userId);
    }

    /**
     * Deactivation keeps every record but blocks sign-in, ends live sessions and tells other modules (through
     * {@link EmployeeEvents.Deactivated}) to cancel or reverse outstanding leave. Activation reverses the status only.
     */
    @Transactional
    public UserSummary setActive(long userId, boolean active, long actingUserId) {
        if (userId == actingUserId) {
            throw ApiException.rule("You cannot change the status of your own account.");
        }
        UserAccount user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (user.isActive() == active) {
            return summary(userId);
        }
        Employee employee = employeeOf(userId);
        Map<String, Object> before = statusSnapshot(user, employee);
        if (active) {
            employee.setExitDate(null);
        } else {
            if (user.hasRole(Role.ADMIN)) {
                guard.requireAnotherActiveAdmin(userId);
            }
            guard.requireNoActiveDirectReports(employee.getId());
            // Someone leaving before their joining date gets an exit date equal to it (the table forbids earlier).
            LocalDate today = time.today();
            employee.setExitDate(today.isBefore(employee.getJoiningDate()) ? employee.getJoiningDate() : today);
        }
        user.setActive(active);
        employee.setStatus(active ? EmployeeStatus.ACTIVE : EmployeeStatus.INACTIVE);
        users.saveAndFlush(user);
        employees.saveAndFlush(employee);
        if (!active) {
            events.publishEvent(new EmployeeEvents.Deactivated(employee.getId(), userId));
            sessions.revokeAll(userId);
        }
        audit.record(AuditCategory.USER, active ? "USER_ACTIVATED" : "USER_DEACTIVATED", "USER", userId,
                (active ? "Activated " : "Deactivated ") + user.getEmail(), before, statusSnapshot(user, employee));
        return summary(userId);
    }

    /** A link an administrator passes on personally, for people who cannot receive email. */
    @Transactional
    public ResetTokens.Link issueResetLink(long userId, long actingUserId) {
        UserAccount user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (!user.isActive()) {
            throw ApiException.rule("Activate this account before issuing a password reset link.");
        }
        ResetTokens.Link link = tokens.issue(userId, actingUserId, properties.passwordResetValidity());
        audit.record(AuditCategory.USER, "RESET_LINK_ISSUED", "USER", userId,
                "Issued a password reset link for " + user.getEmail(), null,
                Map.of("expiresAt", link.expiresAt().toString()));
        return link;
    }

    private UserSummary summary(long userId) {
        return jdbc.sql(SELECT + " " + FROM + " WHERE u.id = ?").param(userId)
                .query(UserAdminService::toSummary).single();
    }

    private Employee employeeOf(long userId) {
        return employees.findByUserId(userId).orElseThrow(() -> ApiException.notFound("Employee"));
    }

    private static Map<String, Object> statusSnapshot(UserAccount user, Employee employee) {
        return AuditSnapshot.of("active", user.isActive(), "status", employee.getStatus(),
                "exitDate", employee.getExitDate());
    }

    private static UserSummary toSummary(ResultSet rs, int row) throws SQLException {
        Array roles = rs.getArray("roles");
        Timestamp lastLogin = rs.getTimestamp("last_login_at");
        return new UserSummary(rs.getLong("user_id"), rs.getLong("employee_id"), rs.getString("email"),
                rs.getString("name"), rs.getString("employee_code"), rs.getString("department"),
                Arrays.stream((String[]) roles.getArray()).map(Role::valueOf).toList(), rs.getBoolean("active"),
                lastLogin == null ? null : lastLogin.toInstant());
    }
}
