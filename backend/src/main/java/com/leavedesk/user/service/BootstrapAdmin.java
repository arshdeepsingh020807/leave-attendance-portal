package com.leavedesk.user.service;

import java.util.EnumSet;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.auth.PasswordPolicy;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.department.Department;
import com.leavedesk.department.DepartmentRepository;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.schedule.WorkScheduleRepository;
import com.leavedesk.user.Role;
import com.leavedesk.user.UserAccount;
import com.leavedesk.user.UserAccountRepository;

/**
 * Creates the first administrator from BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD on a fresh installation.
 * It does nothing while any active administrator exists, so it is safe to leave configured.
 */
@Component
public class BootstrapAdmin {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);
    static final String DEPARTMENT_CODE = "ADMIN";
    static final String EMPLOYEE_CODE = "ADMIN-0001";

    private final UserAccountRepository users;
    private final EmployeeRepository employees;
    private final DepartmentRepository departments;
    private final WorkScheduleRepository schedules;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final OrgTime time;
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;
    private final String email;
    private final String password;

    BootstrapAdmin(UserAccountRepository users, EmployeeRepository employees, DepartmentRepository departments,
            WorkScheduleRepository schedules, PasswordEncoder encoder, AuditService audit, OrgTime time,
            JdbcClient jdbc, TransactionTemplate transactions,
            @Value("${app.bootstrap-admin.email:}") String email,
            @Value("${app.bootstrap-admin.password:}") String password) {
        this.users = users;
        this.employees = employees;
        this.departments = departments;
        this.schedules = schedules;
        this.encoder = encoder;
        this.audit = audit;
        this.time = time;
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.email = email;
        this.password = password;
    }

    @EventListener(ApplicationReadyEvent.class)
    void onReady() {
        if (!email.isBlank() && !password.isBlank()) {
            ensureAdmin(email, password);
        }
    }

    /**
     * @return true if an administrator was created
     * @throws IllegalStateException if the configured password breaks the password policy (startup then fails, so a
     *         weak bootstrap password is never accepted silently)
     */
    boolean ensureAdmin(String adminEmail, String adminPassword) {
        String normalisedEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
        PasswordPolicy.violation(adminPassword, normalisedEmail).ifPresent(problem -> {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD breaks the password policy: " + problem);
        });
        Boolean created = transactions.execute(status -> {
            if (users.countActiveAdmins() > 0) {
                return false;
            }
            if (users.existsByEmail(normalisedEmail)) {
                throw new IllegalStateException("BOOTSTRAP_ADMIN_EMAIL belongs to an existing account; "
                        + "grant it the Administrator role directly in the database instead.");
            }
            Department department = departments.findByCode(DEPARTMENT_CODE).orElseGet(() -> departments.save(
                    new Department(DEPARTMENT_CODE, "Administration", "System administration")));
            UserAccount user = users.save(new UserAccount(normalisedEmail, encoder.encode(adminPassword),
                    EnumSet.of(Role.EMPLOYEE, Role.ADMIN)));
            long policyId = jdbc.sql("SELECT id FROM leave_policy WHERE is_default").query(Long.class).single();
            Employee employee = employees.save(new Employee(user, EMPLOYEE_CODE, "System", "Administrator",
                    "Administrator", department, time.today(), policyId,
                    schedules.findByIsDefaultTrue().orElseThrow()));
            audit.record(AuditCategory.USER, "BOOTSTRAP_ADMIN_CREATED", "USER", user.getId(),
                    "Created the first administrator account " + normalisedEmail);
            log.info("Created the bootstrap administrator account (employee {})", employee.getId());
            return true;
        });
        return Boolean.TRUE.equals(created);
    }
}
