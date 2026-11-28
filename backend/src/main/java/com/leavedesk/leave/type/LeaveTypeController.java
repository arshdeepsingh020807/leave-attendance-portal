package com.leavedesk.leave.type;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.leave.type.LeaveTypeDtos.LeaveTypeRequest;
import com.leavedesk.leave.type.LeaveTypeDtos.LeaveTypeResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/leave-types")
class LeaveTypeController {

    private final LeaveTypeService service;

    LeaveTypeController(LeaveTypeService service) {
        this.service = service;
    }

    @GetMapping
    List<LeaveTypeResponse> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        if (includeInactive && !user.has(Permission.POLICY_MANAGE)) {
            throw ApiException.forbidden();
        }
        return service.list(includeInactive);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('POLICY_MANAGE')")
    LeaveTypeResponse create(@Valid @RequestBody LeaveTypeRequest body) {
        return service.create(body);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('POLICY_MANAGE')")
    LeaveTypeResponse update(@PathVariable long id, @Valid @RequestBody LeaveTypeRequest body) {
        return service.update(id, body);
    }
}
