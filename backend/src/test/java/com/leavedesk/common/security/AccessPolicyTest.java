package com.leavedesk.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.user.Role;

class AccessPolicyTest {

    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final AccessPolicy policy = new AccessPolicy(employees);

    private static AuthenticatedUser user(long employeeId, Permission... permissions) {
        Set<Permission> granted = permissions.length == 0 ? EnumSet.noneOf(Permission.class) : EnumSet.of(permissions[0], permissions);
        return new AuthenticatedUser(employeeId + 100, employeeId, "u" + employeeId + "@x.com", "U", EnumSet.of(Role.EMPLOYEE),
                granted, true, null);
    }

    @Test
    void employeesSeeOnlyThemselves() {
        AuthenticatedUser employee = user(1, Permission.SELF_SERVICE);
        assertThat(policy.canViewEmployee(employee, 1)).isTrue();
        assertThat(policy.canViewEmployee(employee, 2)).isFalse();
        assertThatThrownBy(() -> policy.requireViewLeaveOf(employee, 2)).isInstanceOf(ApiException.class);
        verify(employees, never()).isDirectReport(2L, 1L);
    }

    @Test
    void managersSeeDirectReportsOnly() {
        AuthenticatedUser manager = user(10, Permission.SELF_SERVICE, Permission.TEAM_VIEW);
        when(employees.isDirectReport(11L, 10L)).thenReturn(true);
        assertThat(policy.canViewLeaveOf(manager, 11)).isTrue();
        assertThat(policy.canViewAttendanceOf(manager, 11)).isTrue();
        assertThat(policy.canViewEmployee(manager, 12)).isFalse();
    }

    @Test
    void requireMethodsThrowOnlyWhenAccessIsMissing() {
        AuthenticatedUser employee = user(1, Permission.SELF_SERVICE);
        policy.requireViewEmployee(employee, 1);
        policy.requireViewAttendanceOf(employee, 1);
        policy.requireViewLeaveOf(employee, 1);
        assertThatThrownBy(() -> policy.requireViewEmployee(employee, 2)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> policy.requireViewAttendanceOf(employee, 2)).isInstanceOf(ApiException.class);
    }

    @Test
    void organisationWidePermissionsSeeEveryone() {
        assertThat(policy.canViewEmployee(user(1, Permission.EMPLOYEE_VIEW_ALL), 99)).isTrue();
        assertThat(policy.canViewLeaveOf(user(1, Permission.LEAVE_VIEW_ALL), 99)).isTrue();
        assertThat(policy.canViewAttendanceOf(user(1, Permission.ATTENDANCE_MANAGE), 99)).isTrue();
        assertThat(policy.canViewLeaveOf(user(1, Permission.EMPLOYEE_VIEW_ALL), 99)).isFalse();
    }
}
