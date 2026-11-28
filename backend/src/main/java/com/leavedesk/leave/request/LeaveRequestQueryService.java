package com.leavedesk.leave.request;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AccessPolicy;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.leave.balance.BalanceStore;
import com.leavedesk.leave.request.LeaveRequestDtos.AllowedAction;
import com.leavedesk.leave.request.LeaveRequestDtos.BalanceView;
import com.leavedesk.leave.request.LeaveRequestDtos.Detail;
import com.leavedesk.leave.request.LeaveRequestDtos.EmployeeRef;
import com.leavedesk.leave.request.LeaveRequestDtos.Item;
import com.leavedesk.leave.request.LeaveRequestDtos.TimelineEntry;
import com.leavedesk.leave.request.LeaveRequestDtos.TypeRef;
import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveStatus;

/** Read access to leave requests, scoped to what the signed-in user may see. */
@Service
public class LeaveRequestQueryService {

    private static final Map<String, String> SORTABLE = Map.of(
            "submittedAt", "submittedAt", "startDate", "startDate", "status", "status");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("submittedAt"));

    private final LeaveRequestRepository requests;
    private final ApprovalLog approvals;
    private final BalanceStore balances;
    private final ReviewAuthority authority;
    private final AccessPolicy access;
    private final OrgTime time;

    public LeaveRequestQueryService(LeaveRequestRepository requests, ApprovalLog approvals, BalanceStore balances,
            ReviewAuthority authority, AccessPolicy access, OrgTime time) {
        this.requests = requests;
        this.approvals = approvals;
        this.balances = balances;
        this.authority = authority;
        this.access = access;
        this.time = time;
    }

    public enum Scope { MINE, TEAM, ALL }

    public record Filter(Scope scope, LeaveStatus status, LocalDate from, LocalDate to, Long employeeId,
            Long leaveTypeId) {
    }

    @Transactional(readOnly = true)
    public PageResponse<Item> list(AuthenticatedUser user, Filter filter, PageQuery page) {
        Specification<LeaveRequest> spec = scope(user, filter);
        if (filter.status() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), filter.status()));
        }
        if (filter.from() != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("endDate"), filter.from()));
        }
        if (filter.to() != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("startDate"), filter.to()));
        }
        if (filter.leaveTypeId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("leaveType").get("id"), filter.leaveTypeId()));
        }
        return PageResponse.of(requests.findAll(spec, page.toPageable(SORTABLE, DEFAULT_SORT)), Item::of);
    }

    private Specification<LeaveRequest> scope(AuthenticatedUser user, Filter filter) {
        Long employeeId = filter.employeeId();
        return switch (filter.scope()) {
            case MINE -> {
                if (employeeId != null && employeeId != user.employeeId()) {
                    throw new ApiException(ErrorCode.VALIDATION_FAILED,
                            "Use scope=team or scope=all to see another employee's leave.");
                }
                yield employeeIs(user.employeeId());
            }
            case TEAM -> {
                if (!user.has(Permission.TEAM_VIEW)
                        || employeeId != null && !access.isManagerOf(user, employeeId)) {
                    throw ApiException.forbidden();
                }
                Specification<LeaveRequest> team = (root, query, cb) ->
                        cb.equal(root.get("employee").get("manager").get("id"), user.employeeId());
                yield employeeId == null ? team : team.and(employeeIs(employeeId));
            }
            case ALL -> {
                if (!user.has(Permission.LEAVE_VIEW_ALL)) {
                    throw ApiException.forbidden();
                }
                yield employeeId == null ? Specification.unrestricted() : employeeIs(employeeId);
            }
        };
    }

    private static Specification<LeaveRequest> employeeIs(long employeeId) {
        return (root, query, cb) -> cb.equal(root.get("employee").get("id"), employeeId);
    }

    /**
     * The request as the user may see it. Besides the usual leave access, whoever can review the request now (for
     * example an administrator standing in for HR) may open it.
     */
    @Transactional(readOnly = true)
    public Detail detail(AuthenticatedUser user, long id) {
        LeaveRequest request = load(id);
        if (!access.canViewLeaveOf(user, request.getEmployee().getId())
                && !(request.getStatus().isPending() && authority.canReviewNow(user, request))) {
            throw ApiException.forbidden();
        }
        return detail(user, request);
    }

    /** The response to a workflow action the user was just authorised to take. */
    @Transactional(readOnly = true)
    public Detail detailAfterAction(AuthenticatedUser user, long id) {
        return detail(user, load(id));
    }

    private LeaveRequest load(long id) {
        return requests.findWithDetailsById(id).orElseThrow(() -> ApiException.notFound("Leave request"));
    }

    private Detail detail(AuthenticatedUser user, LeaveRequest request) {
        long id = request.getId();
        BalanceView balance = balances.find(request.getEmployee().getId(), request.getLeaveType().getId(),
                request.year()).map(BalanceView::of).orElse(null);
        return new Detail(request.getId(), EmployeeRef.of(request.getEmployee()), TypeRef.of(request.getLeaveType()),
                request.getStartDate(), request.getEndDate(), request.getSession(), request.getDays(),
                request.getStatus(), request.getSubmittedAt(), request.getReason(), request.getOriginalEndDate(),
                request.getDecidedAt(), request.getVersion(),
                approvals.timeline(id).stream().map(TimelineEntry::of).toList(), balance,
                allowedActions(user, request));
    }

    private List<AllowedAction> allowedActions(AuthenticatedUser user, LeaveRequest request) {
        List<AllowedAction> allowed = new ArrayList<>();
        LocalDate today = time.today();
        boolean applicant = user.employeeId() == request.getEmployee().getId();
        if (request.getStatus().isPending() && !applicant && authority.canReviewNow(user, request)) {
            allowed.add(AllowedAction.APPROVE);
            allowed.add(AllowedAction.REJECT);
        }
        if (applicant && request.cancellableOn(today)) {
            allowed.add(AllowedAction.CANCEL);
        }
        if (!applicant && user.has(Permission.LEAVE_APPROVE_HR) && request.curtailableOn(today)) {
            allowed.add(AllowedAction.CURTAIL);
        }
        return allowed;
    }
}
