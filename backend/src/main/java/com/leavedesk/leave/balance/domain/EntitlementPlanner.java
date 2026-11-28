package com.leavedesk.leave.balance.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Works out the entitlement entries a balance should have received by today. Every entry has a stable idempotency
 * key, so the plan can be applied any number of times (on every read, by the daily job, at start-up) and each
 * allocation, accrual and carry-forward is still posted exactly once.
 *
 * <ul>
 * <li>ANNUAL: the full quota, pro-rated in the joining year by the months left including the joining month and
 * rounded down to the nearest half day.</li>
 * <li>MONTHLY: quota / 12 (two decimals, half-down) for every month from January, or the joining month, up to the
 * current month.</li>
 * <li>Carry-forward: once the year has started, the smaller of last year's available balance and the cap.</li>
 * </ul>
 */
public final class EntitlementPlanner {

    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private EntitlementPlanner() {
    }

    /**
     * @param rules all versions of the employee's policy rule for this leave type
     * @param previousAvailable last year's available balance, when last year's balance exists and is capped
     */
    public static List<PlannedEntry> plan(long employeeId, long leaveTypeId, int year, LocalDate joiningDate,
            LocalDate today, List<PolicyRule> rules, Optional<BigDecimal> previousAvailable) {
        List<PlannedEntry> entries = new ArrayList<>();
        if (joiningDate.getYear() > year) {
            return entries;
        }
        LocalDate yearStart = LocalDate.of(year, 1, 1);
        LocalDate entitlementStart = joiningDate.isAfter(yearStart) ? joiningDate : yearStart;
        String suffix = employeeId + ":" + leaveTypeId + ":";

        PolicyRule.inForceOn(rules, entitlementStart)
                .filter(rule -> rule.accrual() == Accrual.ANNUAL)
                .map(rule -> proRated(rule.annualQuota(), entitlementStart.getMonthValue()))
                .filter(amount -> amount.signum() > 0)
                .ifPresent(amount -> entries.add(new PlannedEntry(LedgerEntryType.ALLOCATION, amount,
                        "allocation:" + suffix + year, "Annual allocation for " + year)));

        YearMonth lastMonth = YearMonth.from(today).isBefore(YearMonth.of(year, 12))
                ? YearMonth.from(today) : YearMonth.of(year, 12);
        for (YearMonth accrued = YearMonth.from(entitlementStart); !accrued.isAfter(lastMonth);
                accrued = accrued.plusMonths(1)) {
            YearMonth month = accrued;
            PolicyRule.inForceOn(rules, month.atDay(1))
                    .filter(rule -> rule.accrual() == Accrual.MONTHLY)
                    .map(rule -> monthly(rule.annualQuota()))
                    .filter(amount -> amount.signum() > 0)
                    .ifPresent(amount -> entries.add(new PlannedEntry(LedgerEntryType.ACCRUAL, amount,
                            "accrual:" + suffix + month, "Monthly accrual for " + month)));
        }

        if (!today.isBefore(yearStart) && previousAvailable.isPresent()) {
            PolicyRule.inForceOn(rules, yearStart)
                    .map(rule -> previousAvailable.get().min(rule.carryForwardCap()))
                    .filter(amount -> amount.signum() > 0)
                    .ifPresent(amount -> entries.add(new PlannedEntry(LedgerEntryType.CARRY_FORWARD,
                            amount.setScale(Balance.SCALE, RoundingMode.UNNECESSARY),
                            carryKey(employeeId, leaveTypeId, year), "Carried forward from " + (year - 1))));
        }
        return entries;
    }

    public static String carryKey(long employeeId, long leaveTypeId, int year) {
        return "carry:" + employeeId + ":" + leaveTypeId + ":" + year;
    }

    /** quota × months remaining including the joining month / 12, rounded down to the nearest 0.5. */
    static BigDecimal proRated(BigDecimal quota, int firstMonth) {
        BigDecimal exact = quota.multiply(BigDecimal.valueOf(13L - firstMonth)).divide(TWELVE, 4, RoundingMode.DOWN);
        return exact.multiply(TWO).setScale(0, RoundingMode.FLOOR).divide(TWO, Balance.SCALE, RoundingMode.UNNECESSARY);
    }

    static BigDecimal monthly(BigDecimal quota) {
        return quota.divide(TWELVE, Balance.SCALE, RoundingMode.HALF_DOWN);
    }

    public record PlannedEntry(LedgerEntryType type, BigDecimal amount, String idempotencyKey, String note) {
    }
}
