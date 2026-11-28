package com.leavedesk.employee.api;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.employee.service.EmployeeQueries;
import com.leavedesk.employee.service.EmployeeService;
import com.leavedesk.employee.service.ProfileService;

import jakarta.validation.Valid;

@RestController
class EmployeeController {

    private final EmployeeQueries queries;
    private final EmployeeService employees;
    private final ProfileService profiles;

    EmployeeController(EmployeeQueries queries, EmployeeService employees, ProfileService profiles) {
        this.queries = queries;
        this.employees = employees;
        this.profiles = profiles;
    }

    @GetMapping("/api/employees")
    PageResponse<DirectoryEntry> directory(@RequestParam(required = false) String q,
            @RequestParam(required = false) Long departmentId, @RequestParam(required = false) Long managerId,
            @RequestParam(defaultValue = "ACTIVE") DirectoryStatus status, PageQuery page,
            @AuthenticationPrincipal AuthenticatedUser viewer) {
        return queries.directory(new EmployeeQueries.DirectoryFilter(q, departmentId, managerId, status), page, viewer);
    }

    @GetMapping("/api/employees/{employeeId}")
    EmployeeView view(@PathVariable long employeeId, @AuthenticationPrincipal AuthenticatedUser viewer) {
        return queries.view(employeeId, viewer);
    }

    @PostMapping("/api/employees")
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedEmployee create(@Valid @RequestBody CreateEmployeeRequest body,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return employees.create(body, actor);
    }

    @PutMapping("/api/employees/{employeeId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    EmployeeView update(@PathVariable long employeeId, @Valid @RequestBody UpdateEmployeeRequest body) {
        return employees.update(employeeId, body);
    }

    @GetMapping("/api/me/profile")
    ProfileView profile(@AuthenticationPrincipal AuthenticatedUser user) {
        return profiles.get(user.employeeId());
    }

    @PutMapping("/api/me/profile")
    ProfileView updateProfile(@Valid @RequestBody ProfileUpdateRequest body,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return profiles.update(user.employeeId(), body);
    }

    @GetMapping("/api/lookups")
    Lookups lookups() {
        return queries.lookups();
    }
}
