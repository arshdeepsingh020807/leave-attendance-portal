package com.leavedesk.department;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.audit.AuditSnapshot;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.employee.api.NamedRef;

/** Department management (REQ-EMP-06). */
@Service
public class DepartmentService {

    private final DepartmentRepository departments;
    private final EmployeeRepository employees;
    private final AuditService audit;
    private final JdbcClient jdbc;

    public DepartmentService(DepartmentRepository departments, EmployeeRepository employees, AuditService audit,
            JdbcClient jdbc) {
        this.departments = departments;
        this.employees = employees;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    public record DepartmentView(long id, String code, String name, String description, NamedRef head,
            boolean active, long headcount, int version) {
    }

    /** Every department with its active headcount, in one query. */
    @Transactional(readOnly = true)
    public List<DepartmentView> list() {
        return query("");
    }

    @Transactional
    public DepartmentView create(DepartmentRequest request) {
        Department department = new Department(code(request), request.name().trim(), description(request));
        department.setHead(head(request.headEmployeeId()));
        departments.saveAndFlush(department);
        audit.record(AuditCategory.ORGANIZATION, "DEPARTMENT_CREATED", "DEPARTMENT", department.getId(),
                "Created department " + department.getName(), null, snapshot(department));
        return view(department.getId());
    }

    @Transactional
    public DepartmentView update(long departmentId, DepartmentRequest request) {
        Department department = load(departmentId);
        if (request.version() == null || department.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        Map<String, Object> before = snapshot(department);
        department.setCode(code(request));
        department.setName(request.name().trim());
        department.setDescription(description(request));
        department.setHead(head(request.headEmployeeId()));
        departments.saveAndFlush(department);
        audit.record(AuditCategory.ORGANIZATION, "DEPARTMENT_UPDATED", "DEPARTMENT", departmentId,
                "Updated department " + department.getName(), before, snapshot(department));
        return view(departmentId);
    }

    /** A department with active employees cannot be deactivated; they must be moved first. */
    @Transactional
    public DepartmentView setActive(long departmentId, boolean active) {
        Department department = load(departmentId);
        if (department.isActive() == active) {
            return view(departmentId);
        }
        if (!active && jdbc.sql("SELECT count(*) FROM employee WHERE department_id = ? AND status = 'ACTIVE'")
                .param(departmentId).query(Long.class).single() > 0) {
            throw new ApiException(ErrorCode.DEPARTMENT_IN_USE);
        }
        department.setActive(active);
        departments.saveAndFlush(department);
        audit.record(AuditCategory.ORGANIZATION, active ? "DEPARTMENT_ACTIVATED" : "DEPARTMENT_DEACTIVATED",
                "DEPARTMENT", departmentId, (active ? "Activated" : "Deactivated") + " department "
                        + department.getName(), Map.of("active", !active), Map.of("active", active));
        return view(departmentId);
    }

    private DepartmentView view(long departmentId) {
        return query("WHERE d.id = ?", departmentId).getFirst();
    }

    private List<DepartmentView> query(String condition, Object... params) {
        return jdbc.sql("""
                        SELECT d.id, d.code, d.name, d.description, d.active, d.version, h.id AS head_id,
                               h.first_name || ' ' || h.last_name AS head_name, count(e.id) AS headcount
                        FROM department d
                        LEFT JOIN employee h ON h.id = d.head_employee_id
                        LEFT JOIN employee e ON e.department_id = d.id AND e.status = 'ACTIVE'
                        %s GROUP BY d.id, h.id ORDER BY d.name""".formatted(condition))
                .params(params)
                .query((rs, n) -> {
                    long headId = rs.getLong("head_id");
                    NamedRef head = rs.wasNull() ? null : new NamedRef(headId, rs.getString("head_name"));
                    return new DepartmentView(rs.getLong("id"), rs.getString("code"), rs.getString("name"),
                            rs.getString("description"), head, rs.getBoolean("active"), rs.getLong("headcount"),
                            rs.getInt("version"));
                })
                .list();
    }

    private Department load(long departmentId) {
        return departments.findById(departmentId).orElseThrow(() -> ApiException.notFound("Department"));
    }

    private Employee head(Long employeeId) {
        if (employeeId == null) {
            return null;
        }
        return employees.findById(employeeId).filter(Employee::isActive)
                .orElseThrow(() -> ApiException.rule("Choose an active employee as the department head."));
    }

    private static String code(DepartmentRequest request) {
        return request.code().trim().toUpperCase(Locale.ROOT);
    }

    private static String description(DepartmentRequest request) {
        return request.description() == null || request.description().isBlank() ? null
                : request.description().trim();
    }

    private static Map<String, Object> snapshot(Department department) {
        return AuditSnapshot.of("code", department.getCode(), "name", department.getName(),
                "description", department.getDescription(),
                "headEmployeeId", department.getHead() == null ? null : department.getHead().getId());
    }
}
