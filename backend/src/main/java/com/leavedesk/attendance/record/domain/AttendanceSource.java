package com.leavedesk.attendance.record.domain;

/** Who last wrote the record: the employee's own check-in/out, an approved correction, or an HR edit. */
public enum AttendanceSource {
    SELF, CORRECTION, HR
}
