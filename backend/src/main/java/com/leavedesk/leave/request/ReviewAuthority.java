package com.leavedesk.leave.request;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.employee.Employee;
import com.leavedesk.leave.request.domain.ActingRole;
import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveStatus;
import com.leavedesk.leave.request.domain.LeaveTransitions;
import com.leavedesk.user.Role;

/**
 * Decides in which capacity someone may review a request.
 * <ul>
 * <li>Manager stage: the applicant's current manager, holding LEAVE_APPROVE_MANAGER.</li>
 * <li>HR stage: anyone holding LEAVE_APPROVE_HR other than the applicant and the manager-stage approver; when no
 * such HR user exists, an administrator acts as HR (ADMIN_AS_HR).</li>
 * </ul>
 * Nobody reviews their own request. The capacity is chosen from what the reviewer is allowed to do, not from the
 * request's status, so an HR user approving a request still awaiting its manager gets INVALID_TRANSITION: stages
 * cannot be skipped.
 */
@Component
public class ReviewAuthority {

    private final ApprovalLog approvals;
    private final ApproverDirectory directory;

    public ReviewAuthority(ApprovalLog approvals, ApproverDirectory directory) {
        this.approvals = approvals;
        this.directory = directory;
    }

    /** @throws ApiException SELF_APPROVAL or FORBIDDEN when the user may not review this request at all */
    public ActingRole resolve(AuthenticatedUser actor, LeaveRequest request) {
        Decision decision = decide(actor, request);
        if (decision.denial() != null) {
            throw decision.denial();
        }
        return decision.role();
    }

    /** True when the user could approve or reject the request right now. */
    public boolean canReviewNow(AuthenticatedUser actor, LeaveRequest request) {
        Decision decision = decide(actor, request);
        return decision.role() != null
                && LeaveTransitions.allowed(decision.role().approveAction(), request.getStatus());
    }

    private Decision decide(AuthenticatedUser actor, LeaveRequest request) {
        Employee applicant = request.getEmployee();
        if (actor.employeeId() == applicant.getId()) {
            return Decision.deny(new ApiException(ErrorCode.SELF_APPROVAL));
        }
        boolean manager = actor.has(Permission.LEAVE_APPROVE_MANAGER) && applicant.getManager() != null
                && applicant.getManager().getId() == actor.employeeId();
        if (manager && request.getStatus() == LeaveStatus.PENDING_MANAGER) {
            return Decision.allow(ActingRole.MANAGER);
        }
        Long managerApprover = approvals.managerApproverUserId(request.getId()).orElse(null);
        Optional<ActingRole> hr = hrCapacity(actor, applicant, managerApprover);
        if (hr.isPresent() && managerApprover != null && managerApprover == actor.userId()) {
            return Decision.deny(new ApiException(ErrorCode.FORBIDDEN,
                    "You approved this request as the manager, so another HR user must give the final decision."));
        }
        if (hr.isPresent()) {
            return Decision.allow(hr.get());
        }
        return manager ? Decision.allow(ActingRole.MANAGER) : Decision.deny(ApiException.forbidden());
    }

    private Optional<ActingRole> hrCapacity(AuthenticatedUser actor, Employee applicant, Long managerApprover) {
        if (actor.has(Permission.LEAVE_APPROVE_HR)) {
            return Optional.of(ActingRole.HR);
        }
        boolean fallback = actor.hasRole(Role.ADMIN)
                && directory.hrUsers(applicant.getUser().getId(), managerApprover).isEmpty();
        return fallback ? Optional.of(ActingRole.ADMIN_AS_HR) : Optional.empty();
    }

    private record Decision(ActingRole role, ApiException denial) {

        static Decision allow(ActingRole role) {
            return new Decision(role, null);
        }

        static Decision deny(ApiException denial) {
            return new Decision(null, denial);
        }
    }
}
