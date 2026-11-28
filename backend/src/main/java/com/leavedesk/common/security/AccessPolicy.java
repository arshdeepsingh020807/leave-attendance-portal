package com.leavedesk.common.security;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.employee.EmployeeRepository;

/**
 * Object-level authorisation shared by every feature. Role checks say what kind of action a user may take; these
 * checks decide whose records the action may touch (themselves, their direct reports, or everyone).
 */
@Component
public class AccessPolicy {

    private final EmployeeRepository employees;

    public AccessPolicy(EmployeeRepository employees) {
        this.employees = employees;
    }

    public boolean isSelf(AuthenticatedUser user, long employeeId) {
        return user.employeeId() == employeeId;
    }

    /** Direct reports only; a manager's manager does not inherit access. */
    @Transactional(readOnly = true)
    public boolean isManagerOf(AuthenticatedUser user, long employeeId) {
        return user.has(Permission.TEAM_VIEW) && employees.isDirectReport(employeeId, user.employeeId());
    }

    /** Private profile, attendance, leave and balance data. */
    public boolean canViewEmployee(AuthenticatedUser user, long employeeId) {
        return isSelf(user, employeeId) || user.has(Permission.EMPLOYEE_VIEW_ALL) || isManagerOf(user, employeeId);
    }

    public boolean canViewLeaveOf(AuthenticatedUser user, long employeeId) {
        return isSelf(user, employeeId) || user.has(Permission.LEAVE_VIEW_ALL) || isManagerOf(user, employeeId);
    }

    public boolean canViewAttendanceOf(AuthenticatedUser user, long employeeId) {
        return isSelf(user, employeeId) || user.has(Permission.ATTENDANCE_MANAGE) || isManagerOf(user, employeeId);
    }

    public void requireViewEmployee(AuthenticatedUser user, long employeeId) {
        require(canViewEmployee(user, employeeId));
    }

    public void requireViewLeaveOf(AuthenticatedUser user, long employeeId) {
        require(canViewLeaveOf(user, employeeId));
    }

    public void requireViewAttendanceOf(AuthenticatedUser user, long employeeId) {
        require(canViewAttendanceOf(user, employeeId));
    }

    private static void require(boolean allowed) {
        if (!allowed) {
            throw ApiException.forbidden();
        }
    }
}
