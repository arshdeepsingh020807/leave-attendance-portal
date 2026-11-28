package com.leavedesk.leave.request.domain;

import static com.leavedesk.leave.request.domain.LeaveStatus.APPROVED;
import static com.leavedesk.leave.request.domain.LeaveStatus.CANCELLED;
import static com.leavedesk.leave.request.domain.LeaveStatus.PENDING_HR;
import static com.leavedesk.leave.request.domain.LeaveStatus.PENDING_MANAGER;
import static com.leavedesk.leave.request.domain.LeaveStatus.REJECTED_BY_HR;
import static com.leavedesk.leave.request.domain.LeaveStatus.REJECTED_BY_MANAGER;

import java.util.EnumMap;
import java.util.Map;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

/**
 * The leave state machine as an explicit table: action × current status → next status. Pairs that are not in the
 * table are invalid. SUBMIT is the only action that applies to a request that does not exist yet.
 */
public final class LeaveTransitions {

    private static final Map<LeaveAction, Map<LeaveStatus, LeaveStatus>> TABLE = new EnumMap<>(LeaveAction.class);

    static {
        allow(LeaveAction.MANAGER_APPROVE, PENDING_MANAGER, PENDING_HR);
        allow(LeaveAction.MANAGER_REJECT, PENDING_MANAGER, REJECTED_BY_MANAGER);
        allow(LeaveAction.HR_APPROVE, PENDING_HR, APPROVED);
        allow(LeaveAction.HR_REJECT, PENDING_HR, REJECTED_BY_HR);
        allow(LeaveAction.CANCEL, PENDING_MANAGER, CANCELLED);
        allow(LeaveAction.CANCEL, PENDING_HR, CANCELLED);
        allow(LeaveAction.CANCEL, APPROVED, CANCELLED);
        allow(LeaveAction.CURTAIL, APPROVED, APPROVED);
        allow(LeaveAction.REQUOTE, PENDING_MANAGER, PENDING_MANAGER);
        allow(LeaveAction.REQUOTE, PENDING_HR, PENDING_HR);
        allow(LeaveAction.REQUOTE, APPROVED, APPROVED);
    }

    private LeaveTransitions() {
    }

    private static void allow(LeaveAction action, LeaveStatus from, LeaveStatus to) {
        TABLE.computeIfAbsent(action, a -> new EnumMap<>(LeaveStatus.class)).put(from, to);
    }

    /** The status of a newly submitted request. */
    public static LeaveStatus initial() {
        return PENDING_MANAGER;
    }

    public static boolean allowed(LeaveAction action, LeaveStatus from) {
        return TABLE.getOrDefault(action, Map.of()).containsKey(from);
    }

    /** @throws ApiException INVALID_TRANSITION when the action is not allowed from {@code from} */
    public static LeaveStatus next(LeaveAction action, LeaveStatus from) {
        LeaveStatus to = TABLE.getOrDefault(action, Map.of()).get(from);
        if (to == null) {
            throw new ApiException(ErrorCode.INVALID_TRANSITION,
                    "This action is not allowed because the request is " + from.label() + ".");
        }
        return to;
    }
}
