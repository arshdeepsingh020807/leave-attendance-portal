package com.leavedesk.employee.api;

/** Which employees the directory lists. Anything but ACTIVE needs EMPLOYEE_VIEW_ALL. */
public enum DirectoryStatus {
    ACTIVE, INACTIVE, ALL
}
