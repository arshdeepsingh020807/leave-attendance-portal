package com.leavedesk.leave.request.domain;

/** The capacity in which someone acted on a leave request, as recorded in its history. */
public enum ActingRole {
    EMPLOYEE,
    MANAGER,
    HR,
    /** An administrator giving the HR decision because no other HR user is eligible. */
    ADMIN_AS_HR,
    /** The system acting on its own, for example when an employee is deactivated or a holiday changes. */
    SYSTEM;

    public LeaveAction approveAction() {
        return this == MANAGER ? LeaveAction.MANAGER_APPROVE : LeaveAction.HR_APPROVE;
    }

    public LeaveAction rejectAction() {
        return this == MANAGER ? LeaveAction.MANAGER_REJECT : LeaveAction.HR_REJECT;
    }
}
