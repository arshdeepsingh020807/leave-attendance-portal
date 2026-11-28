package com.leavedesk.leave.workflow;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.leave.request.LeaveRequestDtos.ActionRequest;
import com.leavedesk.leave.request.LeaveRequestDtos.CurtailRequest;
import com.leavedesk.leave.request.LeaveRequestDtos.Detail;
import com.leavedesk.leave.request.LeaveRequestDtos.RejectRequest;
import com.leavedesk.leave.request.LeaveRequestDtos.SubmitRequest;
import com.leavedesk.leave.request.LeaveRequestQueryService;

import jakarta.validation.Valid;

/** Submitting and acting on leave requests. Each action answers with the request as it now stands. */
@RestController
@RequestMapping("/api/leave-requests")
class LeaveActionController {

    private final LeaveWorkflow workflow;
    private final LeaveRequestQueryService queries;

    LeaveActionController(LeaveWorkflow workflow, LeaveRequestQueryService queries) {
        this.workflow = workflow;
        this.queries = queries;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Detail submit(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody SubmitRequest body) {
        return queries.detailAfterAction(user, workflow.submit(user, body));
    }

    @PostMapping("/{id}/approve")
    Detail approve(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody ActionRequest body) {
        workflow.approve(user, id, body.version(), body.remarks());
        return queries.detailAfterAction(user, id);
    }

    @PostMapping("/{id}/reject")
    Detail reject(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody RejectRequest body) {
        workflow.reject(user, id, body.version(), body.remarks());
        return queries.detailAfterAction(user, id);
    }

    @PostMapping("/{id}/cancel")
    Detail cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody ActionRequest body) {
        workflow.cancel(user, id, body.version(), body.remarks());
        return queries.detailAfterAction(user, id);
    }

    @PostMapping("/{id}/curtail")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE_HR')")
    Detail curtail(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody CurtailRequest body) {
        workflow.curtail(user, id, body.version(), body.newEndDate(), body.remarks());
        return queries.detailAfterAction(user, id);
    }
}
