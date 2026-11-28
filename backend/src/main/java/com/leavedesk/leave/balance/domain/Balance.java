package com.leavedesk.leave.balance.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

/**
 * One employee's balance of one leave type for one calendar year. Capped balances (types that require a balance)
 * can never have a negative available amount; uncapped ones only track usage.
 */
public record Balance(long id, long employeeId, long leaveTypeId, int year, boolean capped, BigDecimal allocated,
        BigDecimal carried, BigDecimal adjusted, BigDecimal used, BigDecimal pending) {

    public static final int SCALE = 2;

    public BigDecimal available() {
        return allocated.add(carried).add(adjusted).subtract(used).subtract(pending).setScale(SCALE,
                RoundingMode.UNNECESSARY);
    }

    /** The available amount for capped balances, or null when the type is not limited by a balance. */
    public BigDecimal availableOrNull() {
        return capped ? available() : null;
    }

    public boolean covers(BigDecimal days) {
        return !capped || available().compareTo(days) >= 0;
    }

    /**
     * The balance after an entry, validated against the same rules as the database: positive amounts, no negative
     * usage, allocation, carry-forward or pending, and no negative available amount on a capped balance.
     */
    public Balance apply(LedgerEntryType type, BigDecimal amount) {
        if (!type.acceptsAmount(amount)) {
            throw new IllegalArgumentException(type + " cannot record an amount of " + amount);
        }
        BigDecimal delta = type.delta(amount);
        Balance next = switch (type.column()) {
            case ALLOCATED -> with(allocated.add(delta), carried, adjusted, used, pending);
            case CARRIED -> with(allocated, carried.add(delta), adjusted, used, pending);
            case ADJUSTED -> with(allocated, carried, adjusted.add(delta), used, pending);
            case USED -> with(allocated, carried, adjusted, used.add(delta), pending);
            case PENDING -> with(allocated, carried, adjusted, used, pending.add(delta));
        };
        if (next.used.signum() < 0 || next.pending.signum() < 0 || next.allocated.signum() < 0
                || next.carried.signum() < 0) {
            throw new IllegalStateException(type + " of " + amount + " would make balance " + id + " negative");
        }
        if (capped && next.available().signum() < 0) {
            throw new ApiException(ErrorCode.INSUFFICIENT_BALANCE, "Only " + available()
                    + " days are available; this change needs " + amount.abs().setScale(SCALE) + ".");
        }
        return next;
    }

    private Balance with(BigDecimal newAllocated, BigDecimal newCarried, BigDecimal newAdjusted, BigDecimal newUsed,
            BigDecimal newPending) {
        return new Balance(id, employeeId, leaveTypeId, year, capped, newAllocated, newCarried, newAdjusted, newUsed,
                newPending);
    }
}
