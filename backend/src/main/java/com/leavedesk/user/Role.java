package com.leavedesk.user;

/** Fixed system roles. Their permissions live in the role_permission table and are loaded at sign-in. */
public enum Role {
    EMPLOYEE, MANAGER, HR, ADMIN
}
