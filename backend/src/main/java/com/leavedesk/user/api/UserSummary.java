package com.leavedesk.user.api;

import java.time.Instant;
import java.util.List;

import com.leavedesk.user.Role;

public record UserSummary(long userId, long employeeId, String email, String name, String employeeCode,
        String department, List<Role> roles, boolean active, Instant lastLoginAt) {
}
