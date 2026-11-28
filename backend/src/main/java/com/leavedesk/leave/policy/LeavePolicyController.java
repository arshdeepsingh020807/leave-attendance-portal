package com.leavedesk.leave.policy;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.leave.policy.LeavePolicyDtos.PolicyRequest;
import com.leavedesk.leave.policy.LeavePolicyDtos.PolicyResponse;
import com.leavedesk.leave.policy.LeavePolicyDtos.RulesRequest;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/leave-policies")
@PreAuthorize("hasAuthority('POLICY_MANAGE')")
class LeavePolicyController {

    private final LeavePolicyService service;

    LeavePolicyController(LeavePolicyService service) {
        this.service = service;
    }

    @GetMapping
    List<PolicyResponse> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PolicyResponse create(@Valid @RequestBody PolicyRequest body) {
        return service.create(body);
    }

    @PutMapping("/{id}")
    PolicyResponse update(@PathVariable long id, @Valid @RequestBody PolicyRequest body) {
        return service.update(id, body);
    }

    /** Adds new effective-dated rule versions; they apply to allocations and accruals posted afterwards. */
    @PutMapping("/{id}/rules")
    PolicyResponse saveRules(@PathVariable long id, @Valid @RequestBody RulesRequest body) {
        return service.saveRules(id, body.rules());
    }
}
