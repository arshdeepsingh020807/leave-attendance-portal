package com.leavedesk.employee.api;

import java.time.Instant;

/** The new employee plus a one-time link with which they choose their own password. */
public record CreatedEmployee(EmployeeView employee, String setupUrl, Instant setupExpiresAt) {
}
