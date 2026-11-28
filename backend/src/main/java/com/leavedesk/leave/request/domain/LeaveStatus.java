package com.leavedesk.leave.request.domain;

import java.util.EnumSet;
import java.util.Set;

public enum LeaveStatus {
    PENDING_MANAGER("awaiting manager review"),
    PENDING_HR("awaiting HR review"),
    APPROVED("approved"),
    REJECTED_BY_MANAGER("rejected by the manager"),
    REJECTED_BY_HR("rejected by HR"),
    CANCELLED("cancelled");

    /** Statuses that hold days (reserved or used) and block overlapping requests. */
    public static final Set<LeaveStatus> ACTIVE = EnumSet.of(PENDING_MANAGER, PENDING_HR, APPROVED);

    private final String label;

    LeaveStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isPending() {
        return this == PENDING_MANAGER || this == PENDING_HR;
    }
}
