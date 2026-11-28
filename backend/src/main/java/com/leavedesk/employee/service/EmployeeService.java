package com.leavedesk.employee.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.audit.AuditSnapshot;
import com.leavedesk.auth.AccountMailer;
import com.leavedesk.auth.ResetTokens;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.department.Department;
import com.leavedesk.department.DepartmentRepository;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeEvents;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.employee.api.CreateEmployeeRequest;
import com.leavedesk.employee.api.CreatedEmployee;
import com.leavedesk.employee.api.EmployeeFields;
import com.leavedesk.employee.api.EmployeeView;
import com.leavedesk.employee.api.UpdateEmployeeRequest;
import com.leavedesk.schedule.WorkSchedule;
import com.leavedesk.schedule.WorkScheduleRepository;
import com.leavedesk.user.Role;
import com.leavedesk.user.UserAccount;
import com.leavedesk.user.UserAccountRepository;

/** Creating and editing employee records by HR and administrators (REQ-EMP-01, REQ-EMP-04). */
@Service
public class EmployeeService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmployeeRepository employees;
    private final UserAccountRepository users;
    private final DepartmentRepository departments;
    private final WorkScheduleRepository schedules;
    private final ManagerRules managerRules;
    private final EmployeeQueries queries;
    private final ResetTokens tokens;
    private final AccountMailer mailer;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final JdbcClient jdbc;
    private final Duration setupValidity;

    EmployeeService(EmployeeRepository employees, UserAccountRepository users, DepartmentRepository departments,
            WorkScheduleRepository schedules, ManagerRules managerRules, EmployeeQueries queries, ResetTokens tokens,
            AccountMailer mailer, PasswordEncoder encoder, AuditService audit, ApplicationEventPublisher events,
            JdbcClient jdbc, @Value("${app.security.account-setup-validity:72h}") Duration setupValidity) {
        this.employees = employees;
        this.users = users;
        this.departments = departments;
        this.schedules = schedules;
        this.managerRules = managerRules;
        this.queries = queries;
        this.tokens = tokens;
        this.mailer = mailer;
        this.encoder = encoder;
        this.audit = audit;
        this.events = events;
        this.jdbc = jdbc;
        this.setupValidity = setupValidity;
    }

    /**
     * Creates the account and the employee record together. The account gets a random password nobody knows; the
     * returned single-use link (also emailed when mail is configured) lets the new employee choose their own.
     */
    @Transactional
    public CreatedEmployee create(CreateEmployeeRequest request, AuthenticatedUser actor) {
        Set<Role> roles = EnumSet.of(Role.EMPLOYEE);
        if (request.roles() != null) {
            roles.addAll(request.roles());
        }
        if (roles.size() > 1 && !actor.has(Permission.ROLE_ASSIGN)) {
            throw ApiException.forbidden();
        }
        Department department = activeDepartment(request.departmentId());
        Employee manager = managerRules.validate(null, request.managerId());
        long policyId = request.leavePolicyId() == null
                ? jdbc.sql("SELECT id FROM leave_policy WHERE is_default").query(Long.class).single()
                : activePolicy(request.leavePolicyId());
        WorkSchedule schedule = request.workScheduleId() == null
                ? schedules.findByIsDefaultTrue().orElseThrow() : schedule(request.workScheduleId());

        UserAccount user = users.saveAndFlush(new UserAccount(normalisedEmail(request), unusablePasswordHash(), roles));
        Employee employee = new Employee(user, normalisedCode(request), request.firstName().trim(),
                request.lastName().trim(), request.designation().trim(), department, request.joiningDate(), policyId,
                schedule);
        employee.setEmploymentType(request.employmentType());
        employee.setManager(manager);
        employees.saveAndFlush(employee);

        ResetTokens.Link setup = tokens.issue(user.getId(), actor.userId(), setupValidity);
        if (mailer.enabled()) {
            mailer.sendAccountSetup(user.getEmail(), employee.getFirstName(), setup.url(), setup.expiresAt());
        }
        audit.record(AuditCategory.EMPLOYEE, "EMPLOYEE_CREATED", "EMPLOYEE", employee.getId(),
                "Created employee " + employee.getFullName(), null, snapshot(employee, roles));
        return new CreatedEmployee(queries.toView(employee, true), setup.url(), setup.expiresAt());
    }

    @Transactional
    public EmployeeView update(long employeeId, UpdateEmployeeRequest request) {
        Employee employee = employees.findWithDetailsById(employeeId)
                .orElseThrow(() -> ApiException.notFound("Employee"));
        if (employee.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        Map<String, Object> before = snapshot(employee, employee.getUser().getRoles());
        Long previousManagerId = employee.getManager() == null ? null : employee.getManager().getId();
        if (!Objects.equals(previousManagerId, request.managerId())) {
            employee.setManager(managerRules.validate(employeeId, request.managerId()));
        }
        if (!employee.getDepartment().getId().equals(request.departmentId())) {
            employee.setDepartment(activeDepartment(request.departmentId()));
        }
        if (!employee.getLeavePolicyId().equals(request.leavePolicyId())) {
            employee.setLeavePolicyId(activePolicy(request.leavePolicyId()));
        }
        if (!employee.getWorkSchedule().getId().equals(request.workScheduleId())) {
            employee.setWorkSchedule(schedule(request.workScheduleId()));
        }
        if (employee.getExitDate() != null && request.joiningDate().isAfter(employee.getExitDate())) {
            throw ApiException.rule("The joining date cannot be after the exit date.");
        }
        employee.getUser().setEmail(normalisedEmail(request));
        employee.setEmployeeCode(normalisedCode(request));
        employee.setFirstName(request.firstName().trim());
        employee.setLastName(request.lastName().trim());
        employee.setDesignation(request.designation().trim());
        employee.setJoiningDate(request.joiningDate());
        employee.setEmploymentType(request.employmentType());
        employees.saveAndFlush(employee);

        if (!Objects.equals(previousManagerId, request.managerId())) {
            events.publishEvent(new EmployeeEvents.ManagerChanged(employeeId, previousManagerId,
                    request.managerId()));
        }
        audit.record(AuditCategory.EMPLOYEE, "EMPLOYEE_UPDATED", "EMPLOYEE", employeeId,
                "Updated employee " + employee.getFullName(), before,
                snapshot(employee, employee.getUser().getRoles()));
        return queries.toView(employee, true);
    }

    private Department activeDepartment(long departmentId) {
        return departments.findById(departmentId).filter(Department::isActive)
                .orElseThrow(() -> ApiException.rule("Choose an active department."));
    }

    private long activePolicy(long policyId) {
        Boolean active = jdbc.sql("SELECT active FROM leave_policy WHERE id = ?").param(policyId)
                .query(Boolean.class).optional().orElse(false);
        if (!active) {
            throw ApiException.rule("Choose an active leave policy.");
        }
        return policyId;
    }

    private WorkSchedule schedule(long scheduleId) {
        return schedules.findById(scheduleId).orElseThrow(() -> ApiException.rule("Choose an existing work schedule."));
    }

    private String unusablePasswordHash() {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        return encoder.encode(Base64.getUrlEncoder().withoutPadding().encodeToString(secret));
    }

    private static String normalisedEmail(EmployeeFields fields) {
        return fields.email().trim().toLowerCase(Locale.ROOT);
    }

    private static String normalisedCode(EmployeeFields fields) {
        return fields.employeeCode().trim().toUpperCase(Locale.ROOT);
    }

    private static Map<String, Object> snapshot(Employee employee, Set<Role> roles) {
        return AuditSnapshot.of(
                "employeeCode", employee.getEmployeeCode(),
                "firstName", employee.getFirstName(),
                "lastName", employee.getLastName(),
                "email", employee.getUser().getEmail(),
                "designation", employee.getDesignation(),
                "departmentId", employee.getDepartment().getId(),
                "managerId", employee.getManager() == null ? null : employee.getManager().getId(),
                "joiningDate", employee.getJoiningDate(),
                "employmentType", employee.getEmploymentType(),
                "leavePolicyId", employee.getLeavePolicyId(),
                "workScheduleId", employee.getWorkSchedule().getId(),
                "roles", roles.stream().sorted().toList());
    }
}
