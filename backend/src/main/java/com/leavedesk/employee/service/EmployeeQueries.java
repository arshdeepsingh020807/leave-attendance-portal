package com.leavedesk.employee.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.security.AccessPolicy;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.employee.EmployeeStatus;
import com.leavedesk.employee.api.DirectoryEntry;
import com.leavedesk.employee.api.DirectoryStatus;
import com.leavedesk.employee.api.EmployeeView;
import com.leavedesk.employee.api.Lookups;
import com.leavedesk.employee.api.NamedRef;
import com.leavedesk.search.LikePattern;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;

/** Read side of the employee module: directory, employee record and form lookups (REQ-EMP-02, REQ-RBAC-02/03). */
@Service
public class EmployeeQueries {

    private static final Map<String, String> SORTS = Map.of(
            "name", "firstName",
            "code", "employeeCode",
            "department", "department.name",
            "joiningDate", "joiningDate",
            "designation", "designation");
    private static final Sort TIE_BREAK = Sort.by("lastName", "id");

    private final DirectoryRepository directory;
    private final EmployeeRepository employees;
    private final AccessPolicy access;
    private final JdbcClient jdbc;

    public EmployeeQueries(DirectoryRepository directory, EmployeeRepository employees, AccessPolicy access,
            JdbcClient jdbc) {
        this.directory = directory;
        this.employees = employees;
        this.access = access;
        this.jdbc = jdbc;
    }

    public record DirectoryFilter(String q, Long departmentId, Long managerId, DirectoryStatus status) {
    }

    @Transactional(readOnly = true)
    public PageResponse<DirectoryEntry> directory(DirectoryFilter filter, PageQuery page, AuthenticatedUser viewer) {
        if (filter.status() != DirectoryStatus.ACTIVE && !viewer.has(Permission.EMPLOYEE_VIEW_ALL)) {
            throw ApiException.forbidden();
        }
        Pageable requested = page.toPageable(SORTS, Sort.by("firstName"));
        Pageable pageable = PageRequest.of(requested.getPageNumber(), requested.getPageSize(),
                requested.getSort().and(TIE_BREAK));
        return PageResponse.of(directory.findAll(matching(filter), pageable), EmployeeQueries::toEntry);
    }

    /** Anyone signed in sees the public card of an active colleague; private details need {@link AccessPolicy}. */
    @Transactional(readOnly = true)
    public EmployeeView view(long employeeId, AuthenticatedUser viewer) {
        Employee employee = employees.findWithDetailsById(employeeId)
                .orElseThrow(() -> ApiException.notFound("Employee"));
        boolean allowed = access.canViewEmployee(viewer, employeeId);
        if (!allowed && !employee.isActive()) {
            throw ApiException.notFound("Employee");
        }
        return toView(employee, allowed);
    }

    @Transactional(readOnly = true)
    public Lookups lookups() {
        return new Lookups(
                jdbc.sql("SELECT id, name, code FROM department WHERE active ORDER BY name")
                        .query((rs, n) -> new Lookups.DepartmentOption(rs.getLong("id"), rs.getString("name"),
                                rs.getString("code"))).list(),
                refs("""
                        SELECT e.id, e.first_name || ' ' || e.last_name AS name FROM employee e
                        JOIN user_role r ON r.user_id = e.user_id AND r.role_code = 'MANAGER'
                        WHERE e.status = 'ACTIVE' ORDER BY name"""),
                refs("SELECT id, name FROM leave_policy WHERE active ORDER BY is_default DESC, name"),
                refs("SELECT id, name FROM work_schedule ORDER BY is_default DESC, name"));
    }

    EmployeeView toView(Employee employee, boolean withDetails) {
        EmployeeView.Details details = withDetails ? new EmployeeView.Details(employee.getPhone(),
                employee.getDateOfBirth(), employee.getAddress(), employee.getEmergencyContactName(),
                employee.getEmergencyContactPhone(), employee.getExitDate(), leavePolicy(employee.getLeavePolicyId()),
                new NamedRef(employee.getWorkSchedule().getId(), employee.getWorkSchedule().getName()),
                employee.getUser().getRoles().stream().sorted().toList()) : null;
        return new EmployeeView(employee.getId(), employee.getEmployeeCode(), employee.getFirstName(),
                employee.getLastName(), employee.getFullName(), employee.getUser().getEmail(),
                employee.getDesignation(), department(employee), manager(employee), employee.getJoiningDate(),
                employee.getEmploymentType(), employee.getStatus(), !withDetails, details, employee.getVersion());
    }

    private static Specification<Employee> matching(DirectoryFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.status() != DirectoryStatus.ALL) {
                predicates.add(cb.equal(root.get("status"), EmployeeStatus.valueOf(filter.status().name())));
            }
            if (filter.departmentId() != null) {
                predicates.add(cb.equal(root.get("department").get("id"), filter.departmentId()));
            }
            if (filter.managerId() != null) {
                predicates.add(cb.equal(root.get("manager").get("id"), filter.managerId()));
            }
            if (filter.q() != null && !filter.q().isBlank()) {
                String pattern = LikePattern.contains(filter.q());
                Expression<String> name = cb.lower(
                        cb.concat(cb.concat(root.<String>get("firstName"), " "), root.<String>get("lastName")));
                predicates.add(cb.or(
                        cb.like(name, pattern, LikePattern.ESCAPE),
                        cb.like(cb.lower(root.get("user").<String>get("email")), pattern, LikePattern.ESCAPE),
                        cb.like(cb.lower(root.<String>get("employeeCode")), pattern, LikePattern.ESCAPE)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static DirectoryEntry toEntry(Employee employee) {
        return new DirectoryEntry(employee.getId(), employee.getEmployeeCode(), employee.getFullName(),
                employee.getUser().getEmail(), employee.getDesignation(), department(employee), manager(employee),
                employee.getStatus(), employee.getJoiningDate());
    }

    private static NamedRef department(Employee employee) {
        return new NamedRef(employee.getDepartment().getId(), employee.getDepartment().getName());
    }

    private static NamedRef manager(Employee employee) {
        Employee manager = employee.getManager();
        return manager == null ? null : new NamedRef(manager.getId(), manager.getFullName());
    }

    private NamedRef leavePolicy(long policyId) {
        return new NamedRef(policyId, jdbc.sql("SELECT name FROM leave_policy WHERE id = ?").param(policyId)
                .query(String.class).single());
    }

    private List<NamedRef> refs(String sql) {
        return jdbc.sql(sql).query((rs, n) -> new NamedRef(rs.getLong("id"), rs.getString("name"))).list();
    }
}
