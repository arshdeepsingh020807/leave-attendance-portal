package com.leavedesk.leave.balance.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.leave.balance.domain.LedgerEntryType.BalanceColumn;

@Tag("REQ-LV-07")
class BalanceTest {

    /** allocated 10, carried 2, adjusted 1, used 3, pending 4 → available 6. */
    private static Balance sample(boolean capped) {
        return new Balance(5, 1, 2, 2026, capped, d("10"), d("2"), d("1"), d("3"), d("4"));
    }

    private static BigDecimal d(String value) {
        return new BigDecimal(value).setScale(2);
    }

    @Test
    void availableIsEntitlementMinusUsageAndReservations() {
        assertThat(sample(true).available()).isEqualTo(d("6"));
        assertThat(sample(true).availableOrNull()).isEqualTo(d("6"));
        assertThat(sample(false).availableOrNull()).isNull();
    }

    @ParameterizedTest(name = "{0} moves {1} by {2}")
    @CsvSource({"ALLOCATION, ALLOCATED, 1.5", "ACCRUAL, ALLOCATED, 1.5", "CARRY_FORWARD, CARRIED, 1.5",
            "RESERVE, PENDING, 1.5", "RELEASE, PENDING, -1.5", "DEDUCT, USED, 1.5", "REVERSAL, USED, -1.5",
            "ADJUSTMENT, ADJUSTED, 1.5", "COMP_OFF_CREDIT, ADJUSTED, 1.5", "EXPIRY, ADJUSTED, -1.5"})
    void everyEntryTypeMovesExactlyOneColumn(LedgerEntryType type, BalanceColumn column, String delta) {
        Balance before = sample(true);
        Balance after = before.apply(type, d("1.5"));
        assertThat(type.column()).isEqualTo(column);
        assertThat(type.delta(d("1.5"))).isEqualTo(d(delta));
        for (BalanceColumn each : BalanceColumn.values()) {
            BigDecimal expected = value(before, each).add(each == column ? d(delta) : BigDecimal.ZERO);
            assertThat(value(after, each)).as(each.name()).isEqualTo(expected);
        }
        BigDecimal availableChange = column == BalanceColumn.USED || column == BalanceColumn.PENDING
                ? d(delta).negate() : d(delta);
        assertThat(after.available()).isEqualTo(before.available().add(availableChange));
        assertThat(after.id()).isEqualTo(before.id());
        assertThat(after.capped()).isTrue();
    }

    private static BigDecimal value(Balance balance, BalanceColumn column) {
        return switch (column) {
            case ALLOCATED -> balance.allocated();
            case CARRIED -> balance.carried();
            case ADJUSTED -> balance.adjusted();
            case USED -> balance.used();
            case PENDING -> balance.pending();
        };
    }

    @Test
    void adjustmentsCarryTheirOwnSign() {
        Balance after = sample(true).apply(LedgerEntryType.ADJUSTMENT, d("-2"));
        assertThat(after.adjusted()).isEqualTo(d("-1"));
        assertThat(after.available()).isEqualTo(d("4"));
        assertThat(LedgerEntryType.ADJUSTMENT.acceptsAmount(d("-2"))).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = LedgerEntryType.class, names = "ADJUSTMENT", mode = EnumSource.Mode.EXCLUDE)
    void otherEntriesNeedPositiveAmounts(LedgerEntryType type) {
        assertThat(type.acceptsAmount(d("0.01"))).isTrue();
        assertThatIllegalArgumentException().isThrownBy(() -> sample(true).apply(type, d("-1")));
        assertThatIllegalArgumentException().isThrownBy(() -> sample(true).apply(type, BigDecimal.ZERO));
    }

    @Test
    void adjustmentsCannotBeZero() {
        assertThatIllegalArgumentException().isThrownBy(() -> sample(true).apply(LedgerEntryType.ADJUSTMENT, d("0")));
    }

    @Test
    void cappedBalancesCannotGoBelowZero() {
        Balance exact = sample(true).apply(LedgerEntryType.RESERVE, d("6"));
        assertThat(exact.available()).isEqualTo(d("0"));
        assertThatThrownBy(() -> sample(true).apply(LedgerEntryType.RESERVE, d("6.01")))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.code()).isEqualTo(ErrorCode.INSUFFICIENT_BALANCE);
                    assertThat(ex.getMessage()).isEqualTo("Only 6.00 days are available; this change needs 6.01.");
                });
        assertThatThrownBy(() -> sample(true).apply(LedgerEntryType.EXPIRY, d("7")))
                .isInstanceOf(ApiException.class);
        assertThat(sample(true).covers(d("6"))).isTrue();
        assertThat(sample(true).covers(d("6.01"))).isFalse();
    }

    @Test
    void uncappedBalancesTrackUsageWithoutALimit() {
        Balance after = sample(false).apply(LedgerEntryType.RESERVE, d("50"));
        assertThat(after.pending()).isEqualTo(d("54"));
        assertThat(after.available()).isEqualTo(d("-44"));
        assertThat(sample(false).covers(d("500"))).isTrue();
    }

    @Test
    void usageAndReservationsCannotBecomeNegative() {
        assertThatIllegalStateException().isThrownBy(() -> sample(false).apply(LedgerEntryType.RELEASE, d("4.01")));
        assertThatIllegalStateException().isThrownBy(() -> sample(false).apply(LedgerEntryType.REVERSAL, d("3.01")));
        assertThat(sample(false).apply(LedgerEntryType.RELEASE, d("4")).pending()).isEqualTo(d("0"));
        assertThat(sample(false).apply(LedgerEntryType.REVERSAL, d("3")).used()).isEqualTo(d("0"));
    }

    @Test
    void anEmptyBalanceAcceptsChangesThatLeaveEveryColumnAtZero() {
        Balance empty = new Balance(9, 1, 2, 2026, true, d("0"), d("0"), d("0"), d("0"), d("0"));
        Balance credited = empty.apply(LedgerEntryType.COMP_OFF_CREDIT, d("1"));
        assertThat(credited.adjusted()).isEqualTo(d("1"));
        assertThat(credited.used()).isEqualTo(d("0"));
        assertThat(credited.apply(LedgerEntryType.EXPIRY, d("1")).available()).isEqualTo(d("0"));
        assertThat(empty.covers(d("0"))).isTrue();
        assertThat(empty.covers(d("0.01"))).isFalse();
    }

    @Test
    void columnNamesMatchTheTable() {
        assertThat(BalanceColumn.PENDING.sqlName()).isEqualTo("pending");
        assertThat(BalanceColumn.ALLOCATED.sqlName()).isEqualTo("allocated");
    }
}
