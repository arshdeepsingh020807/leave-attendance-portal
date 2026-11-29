package com.leavedesk.dashboard;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.dashboard.DashboardViews.AdminDashboard;
import com.leavedesk.dashboard.DashboardViews.EmployeeDashboard;
import com.leavedesk.dashboard.DashboardViews.HrDashboard;
import com.leavedesk.dashboard.DashboardViews.ManagerDashboard;

/** One endpoint per role dashboard, each computed from the live records (REQ-DASH-01..04). */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final EmployeeDashboardService employee;
    private final ManagerDashboardService manager;
    private final HrDashboardService hr;
    private final AdminDashboardService admin;

    public DashboardController(EmployeeDashboardService employee, ManagerDashboardService manager,
            HrDashboardService hr, AdminDashboardService admin) {
        this.employee = employee;
        this.manager = manager;
        this.hr = hr;
        this.admin = admin;
    }

    /** Every signed-in user has an employee record, so everyone has a personal dashboard. */
    @GetMapping("/employee")
    public EmployeeDashboard employee(@AuthenticationPrincipal AuthenticatedUser user) {
        return employee.of(user);
    }

    @GetMapping("/manager")
    @PreAuthorize("hasAuthority('TEAM_VIEW')")
    public ManagerDashboard manager(@AuthenticationPrincipal AuthenticatedUser user) {
        return manager.of(user);
    }

    @GetMapping("/hr")
    @PreAuthorize("hasAuthority('REPORT_ORG') and hasAnyAuthority('LEAVE_APPROVE_HR', 'ATTENDANCE_MANAGE')")
    public HrDashboard hr() {
        return hr.of();
    }

    @GetMapping("/admin")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public AdminDashboard admin() {
        return admin.of();
    }
}
