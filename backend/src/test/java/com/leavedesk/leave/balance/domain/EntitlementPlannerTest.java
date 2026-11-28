package com.leavedesk.leave.balance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.leavedesk.leave.balance.domain.EntitlementPlanner.PlannedEntry;

class EntitlementPlannerTest {

    private static final LocalDate LONG_AGO = LocalDate.of(2020, 1, 1);
    private static final LocalDate JUNE_10 = LocalDate.of(2026, 6, 10);

    private static PolicyRule rule(String quota, Accrual accrual, String cap, LocalDate from) {
        return new PolicyRule(new BigDecimal(quota), accrual, new BigDecimal(cap), from);
    }

    private static List<PlannedEntry> plan(int year, LocalDate joined, LocalDate today, List<PolicyRule> rules,
            String previousAvailable) {
        return EntitlementPlanner.plan(7, 3, year, joined, today, rules,
                Optional.ofNullable(previousAvailable).map(BigDecimal::new));
    }

    @Test
    @Tag("REQ-LV-08")
    void annualQuotaIsGrantedInFullForEmployeesWhoJoinedEarlier() {
        List<PlannedEntry> entries = plan(2026, LocalDate.of(2025, 9, 1), JUNE_10,
                List.of(rule("10", Accrual.ANNUAL, "0", LONG_AGO)), null);
        assertThat(entries).containsExactly(new PlannedEntry(LedgerEntryType.ALLOCATION, new BigDecimal("10.00"),
                "allocation:7:3:2026", "Annual allocation for 2026"));
    }

    @ParameterizedTest(name = "joined {0}: {1}")
    @Tag("REQ-LV-08")
    @CsvSource({"2026-01-20, 10.00", "2026-02-01, 9.00", "2026-03-15, 8.00", "2026-06-30, 5.50",
            "2026-07-01, 5.00", "2026-12-31, 0.50"})
    void annualQuotaIsProRatedByJoiningMonthAndRoundedDownToHalfDays(LocalDate joined, String expected) {
        List<PlannedEntry> entries = plan(2026, joined, JUNE_10, List.of(rule("10", Accrual.ANNUAL, "0", LONG_AGO)),
                null);
        assertThat(entries).extracting(PlannedEntry::amount).containsExactly(new BigDecimal(expected));
    }

    @Test
    @Tag("REQ-LV-08")
    void proRatingRoundsDownToTheNearestHalf() {
        assertThat(EntitlementPlanner.proRated(new BigDecimal("12"), 6)).isEqualByComparingTo("7");
        assertThat(EntitlementPlanner.proRated(new BigDecimal("15"), 8)).isEqualByComparingTo("6.0");
        assertThat(EntitlementPlanner.proRated(new BigDecimal("13"), 2)).isEqualByComparingTo("11.5");
        assertThat(EntitlementPlanner.proRated(new BigDecimal("1"), 12)).isEqualByComparingTo("0");
    }

    @Test
    @Tag("REQ-LV-08")
    void monthlyQuotaAccruesForEachMonthUpToTheCurrentOneWithIdempotencyKeys() {
        List<PlannedEntry> entries = plan(2026, LONG_AGO, JUNE_10, List.of(rule("15", Accrual.MONTHLY, "0", LONG_AGO)),
                null);
        assertThat(entries).hasSize(6).allSatisfy(entry -> {
            assertThat(entry.type()).isEqualTo(LedgerEntryType.ACCRUAL);
            assertThat(entry.amount()).isEqualTo(new BigDecimal("1.25"));
        });
        assertThat(entries).extracting(PlannedEntry::idempotencyKey)
                .containsExactly("accrual:7:3:2026-01", "accrual:7:3:2026-02", "accrual:7:3:2026-03",
                        "accrual:7:3:2026-04", "accrual:7:3:2026-05", "accrual:7:3:2026-06");
        assertThat(entries.getFirst().note()).isEqualTo("Monthly accrual for 2026-01");
    }

    @Test
    @Tag("REQ-LV-08")
    void monthlyAccrualStartsInTheJoiningMonthAndRoundsHalfDown() {
        List<PlannedEntry> entries = plan(2026, LocalDate.of(2026, 4, 28), JUNE_10,
                List.of(rule("10", Accrual.MONTHLY, "0", LONG_AGO)), null);
        assertThat(entries).extracting(PlannedEntry::idempotencyKey)
                .containsExactly("accrual:7:3:2026-04", "accrual:7:3:2026-05", "accrual:7:3:2026-06");
        assertThat(entries).extracting(PlannedEntry::amount).containsOnly(new BigDecimal("0.83"));
        assertThat(EntitlementPlanner.monthly(new BigDecimal("0.30"))).isEqualByComparingTo("0.02");
        assertThat(EntitlementPlanner.monthly(new BigDecimal("0.06"))).isEqualByComparingTo("0.00");
    }

    @Test
    @Tag("REQ-LV-08")
    void pastYearsAccrueAllTwelveMonthsAndFutureYearsNone() {
        List<PolicyRule> monthly = List.of(rule("12", Accrual.MONTHLY, "0", LONG_AGO));
        assertThat(plan(2025, LONG_AGO, JUNE_10, monthly, null)).hasSize(12)
                .last().extracting(PlannedEntry::idempotencyKey).isEqualTo("accrual:7:3:2025-12");
        assertThat(plan(2027, LONG_AGO, JUNE_10, monthly, null)).isEmpty();
        assertThat(plan(2026, LONG_AGO, LocalDate.of(2026, 12, 31), monthly, null)).hasSize(12);
    }

    @Test
    @Tag("REQ-LV-08")
    void nothingIsGrantedBeforeJoiningOrWithoutARule() {
        List<PolicyRule> annual = List.of(rule("10", Accrual.ANNUAL, "5", LONG_AGO));
        assertThat(plan(2026, LocalDate.of(2027, 1, 1), JUNE_10, annual, "3")).isEmpty();
        assertThat(plan(2026, LONG_AGO, JUNE_10, List.of(), "3")).isEmpty();
        assertThat(plan(2026, LONG_AGO, JUNE_10, List.of(rule("0", Accrual.NONE, "0", LONG_AGO)), null)).isEmpty();
        assertThat(plan(2026, LONG_AGO, JUNE_10, List.of(rule("0", Accrual.ANNUAL, "0", LONG_AGO)), null)).isEmpty();
        assertThat(plan(2026, LONG_AGO, JUNE_10, List.of(rule("0", Accrual.MONTHLY, "0", LONG_AGO)), null)).isEmpty();
        assertThat(plan(2026, LONG_AGO, JUNE_10, List.of(rule("0.06", Accrual.MONTHLY, "0", LONG_AGO)), null))
                .isEmpty();
    }

    @Test
    @Tag("REQ-LV-02")
    void theRuleVersionInForceDecidesEachEntry() {
        List<PolicyRule> versions = List.of(rule("12", Accrual.MONTHLY, "0", LONG_AGO),
                rule("24", Accrual.MONTHLY, "0", LocalDate.of(2026, 4, 1)),
                rule("36", Accrual.MONTHLY, "0", LocalDate.of(2026, 5, 15)));
        assertThat(plan(2026, LONG_AGO, JUNE_10, versions, null)).extracting(PlannedEntry::amount)
                .containsExactly(new BigDecimal("1.00"), new BigDecimal("1.00"), new BigDecimal("1.00"),
                        new BigDecimal("2.00"), new BigDecimal("2.00"), new BigDecimal("3.00"));
        List<PolicyRule> switched = List.of(rule("12", Accrual.ANNUAL, "0", LONG_AGO),
                rule("12", Accrual.MONTHLY, "0", LocalDate.of(2026, 1, 2)));
        assertThat(plan(2026, LONG_AGO, JUNE_10, switched, null)).extracting(PlannedEntry::type)
                .containsExactly(LedgerEntryType.ALLOCATION, LedgerEntryType.ACCRUAL, LedgerEntryType.ACCRUAL,
                        LedgerEntryType.ACCRUAL, LedgerEntryType.ACCRUAL, LedgerEntryType.ACCRUAL);
        assertThat(PolicyRule.inForceOn(versions, LocalDate.of(2019, 12, 31))).isEmpty();
        assertThat(PolicyRule.inForceOn(versions, LocalDate.of(2026, 5, 15))).contains(versions.get(2));
    }

    @Test
    @Tag("REQ-LV-09")
    void carryForwardIsCappedAndPostedOnceTheYearHasStarted() {
        List<PolicyRule> rules = List.of(rule("0", Accrual.NONE, "30", LONG_AGO));
        assertThat(plan(2026, LONG_AGO, JUNE_10, rules, "12.5")).containsExactly(new PlannedEntry(
                LedgerEntryType.CARRY_FORWARD, new BigDecimal("12.50"), "carry:7:3:2026", "Carried forward from 2025"));
        assertThat(plan(2026, LONG_AGO, JUNE_10, rules, "45")).extracting(PlannedEntry::amount)
                .containsExactly(new BigDecimal("30.00"));
        assertThat(plan(2026, LONG_AGO, LocalDate.of(2025, 12, 31), rules, "12")).isEmpty();
        assertThat(plan(2026, LONG_AGO, LocalDate.of(2026, 1, 1), rules, "12")).hasSize(1);
        assertThat(plan(2026, LONG_AGO, JUNE_10, rules, "0")).isEmpty();
        assertThat(plan(2026, LONG_AGO, JUNE_10, rules, null)).isEmpty();
        assertThat(plan(2026, LONG_AGO, JUNE_10, List.of(rule("0", Accrual.NONE, "0", LONG_AGO)), "9")).isEmpty();
        assertThat(EntitlementPlanner.carryKey(7, 3, 2026)).isEqualTo("carry:7:3:2026");
    }
}
