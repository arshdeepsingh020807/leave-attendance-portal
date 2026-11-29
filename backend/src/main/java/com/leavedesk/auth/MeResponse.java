package com.leavedesk.auth;

import java.time.OffsetDateTime;
import java.util.Set;

import com.leavedesk.common.security.Permission;
import com.leavedesk.user.Role;

public record MeResponse(long userId, long employeeId, String email, String displayName, String designation,
        String department, Set<Role> roles, Set<Permission> permissions, boolean mustChangePassword, String timezone,
        OffsetDateTime serverTime) {
}
