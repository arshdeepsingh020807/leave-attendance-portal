package com.leavedesk.employee.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongFunction;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.user.Role;

/** Who may be assigned as an employee's reporting manager (REQ-EMP-04). */
@Component
class ManagerRules {

    private final EmployeeRepository employees;
    private final JdbcClient jdbc;

    ManagerRules(EmployeeRepository employees, JdbcClient jdbc) {
        this.employees = employees;
        this.jdbc = jdbc;
    }

    /**
     * @param employeeId the employee being changed, or null for a new employee (who cannot be in any chain yet)
     * @return the manager to assign, or null when {@code managerId} is null
     */
    Employee validate(Long employeeId, Long managerId) {
        if (managerId == null) {
            return null;
        }
        if (managerId.equals(employeeId)) {
            throw ApiException.rule("An employee cannot be their own manager.");
        }
        Employee manager = employees.findWithDetailsById(managerId)
                .orElseThrow(() -> ApiException.rule("The selected manager does not exist."));
        if (!manager.isActive()) {
            throw ApiException.rule(manager.getFullName() + " is inactive and cannot be assigned as a manager.");
        }
        if (!manager.getUser().hasRole(Role.MANAGER)) {
            throw ApiException.rule(manager.getFullName() + " does not have the Manager role.");
        }
        if (employeeId != null && createsCycle(employeeId, managerId, this::managerOf)) {
            throw ApiException.rule(manager.getFullName()
                    + " already reports to this employee, directly or indirectly, so cannot be their manager.");
        }
        return manager;
    }

    /**
     * Walks up the reporting line from the proposed manager. Reaching the employee means the assignment would close
     * a loop. A loop already present higher up (which these rules prevent) ends the walk instead of hanging it.
     */
    static boolean createsCycle(long employeeId, long proposedManagerId, LongFunction<Long> managerOf) {
        Set<Long> visited = new HashSet<>();
        Long current = proposedManagerId;
        while (current != null && visited.add(current)) {
            if (current == employeeId) {
                return true;
            }
            current = managerOf.apply(current);
        }
        return false;
    }

    private Long managerOf(long employeeId) {
        List<Long> managers = jdbc.sql("SELECT manager_id FROM employee WHERE id = ? AND manager_id IS NOT NULL")
                .param(employeeId).query(Long.class).list();
        return managers.isEmpty() ? null : managers.getFirst();
    }
}
