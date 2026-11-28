package com.leavedesk.common.security;

/** Permission codes granted through roles (see the role_permission table). Used as Spring Security authorities. */
public enum Permission {
    SELF_SERVICE,
    TEAM_VIEW,
    LEAVE_APPROVE_MANAGER,
    REPORT_TEAM,
    EMPLOYEE_VIEW_ALL,
    EMPLOYEE_MANAGE,
    LEAVE_VIEW_ALL,
    LEAVE_APPROVE_HR,
    ATTENDANCE_MANAGE,
    POLICY_MANAGE,
    BALANCE_ADJUST,
    HOLIDAY_MANAGE,
    REPORT_ORG,
    AUDIT_VIEW,
    AUDIT_VIEW_ALL,
    USER_MANAGE,
    ROLE_ASSIGN,
    DEPARTMENT_MANAGE,
    SETTINGS_MANAGE
}
