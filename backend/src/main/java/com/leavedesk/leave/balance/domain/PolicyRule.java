package com.leavedesk.leave.balance.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** One effective-dated version of a policy's entitlement for a leave type. */
public record PolicyRule(BigDecimal annualQuota, Accrual accrual, BigDecimal carryForwardCap, LocalDate effectiveFrom) {

    /** The version in force on {@code date}: the latest one that took effect on or before it. */
    public static Optional<PolicyRule> inForceOn(List<PolicyRule> versions, LocalDate date) {
        return versions.stream()
                .filter(rule -> !rule.effectiveFrom().isAfter(date))
                .max(Comparator.comparing(PolicyRule::effectiveFrom));
    }
}
