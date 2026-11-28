package com.leavedesk.department;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.department.DepartmentService.DepartmentView;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping("/api/departments")
class DepartmentController {

    private final DepartmentService departments;

    DepartmentController(DepartmentService departments) {
        this.departments = departments;
    }

    record StatusRequest(@NotNull(message = "Choose whether the department is active.") Boolean active) {
    }

    @GetMapping
    List<DepartmentView> list() {
        return departments.list();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('DEPARTMENT_MANAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    DepartmentView create(@Valid @RequestBody DepartmentRequest body) {
        return departments.create(body);
    }

    @PutMapping("/{departmentId}")
    @PreAuthorize("hasAuthority('DEPARTMENT_MANAGE')")
    DepartmentView update(@PathVariable long departmentId, @Valid @RequestBody DepartmentRequest body) {
        return departments.update(departmentId, body);
    }

    @PatchMapping("/{departmentId}/status")
    @PreAuthorize("hasAuthority('DEPARTMENT_MANAGE')")
    DepartmentView setStatus(@PathVariable long departmentId, @Valid @RequestBody StatusRequest body) {
        return departments.setActive(departmentId, body.active());
    }
}
