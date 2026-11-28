package com.leavedesk.attendance.correction.domain;

/** A correction is reviewed once: pending → approved, rejected or (by the employee) cancelled. */
public enum CorrectionStatus {
    PENDING, APPROVED, REJECTED, CANCELLED
}
