package com.leavedesk.leave.request.domain;

/** Everything that can happen to a leave request, and the action name recorded in its approval history. */
public enum LeaveAction {
    SUBMIT("SUBMIT"),
    MANAGER_APPROVE("APPROVE"),
    MANAGER_REJECT("REJECT"),
    HR_APPROVE("APPROVE"),
    HR_REJECT("REJECT"),
    CANCEL("CANCEL"),
    CURTAIL("CURTAIL"),
    REQUOTE("REQUOTE");

    private final String recordedAs;

    LeaveAction(String recordedAs) {
        this.recordedAs = recordedAs;
    }

    public String recordedAs() {
        return recordedAs;
    }
}
