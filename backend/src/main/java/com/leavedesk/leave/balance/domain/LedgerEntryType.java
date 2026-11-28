package com.leavedesk.leave.balance.domain;

import java.math.BigDecimal;

/**
 * Every way a balance can change, and which balance column the change moves. Amounts are positive except for
 * {@link #ADJUSTMENT}, which carries its own sign.
 */
public enum LedgerEntryType {
    ALLOCATION(BalanceColumn.ALLOCATED, 1),
    ACCRUAL(BalanceColumn.ALLOCATED, 1),
    CARRY_FORWARD(BalanceColumn.CARRIED, 1),
    RESERVE(BalanceColumn.PENDING, 1),
    RELEASE(BalanceColumn.PENDING, -1),
    DEDUCT(BalanceColumn.USED, 1),
    REVERSAL(BalanceColumn.USED, -1),
    ADJUSTMENT(BalanceColumn.ADJUSTED, 1),
    COMP_OFF_CREDIT(BalanceColumn.ADJUSTED, 1),
    EXPIRY(BalanceColumn.ADJUSTED, -1);

    private final BalanceColumn column;
    private final int direction;

    LedgerEntryType(BalanceColumn column, int direction) {
        this.column = column;
        this.direction = direction;
    }

    public BalanceColumn column() {
        return column;
    }

    /** Only adjustments may be negative; every other entry records a positive quantity. */
    public boolean acceptsAmount(BigDecimal amount) {
        return this == ADJUSTMENT ? amount.signum() != 0 : amount.signum() > 0;
    }

    /** The signed change this entry makes to its column. */
    public BigDecimal delta(BigDecimal amount) {
        return direction > 0 ? amount : amount.negate();
    }

    public enum BalanceColumn {
        ALLOCATED, CARRIED, ADJUSTED, USED, PENDING;

        public String sqlName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }
}
