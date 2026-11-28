package com.leavedesk.leave.balance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.leave.balance.domain.Accrual;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.balance.domain.EntitlementPlanner;
import com.leavedesk.leave.balance.domain.EntitlementPlanner.PlannedEntry;
import com.leavedesk.leave.balance.domain.PolicyRule;
import com.leavedesk.leave.type.LeaveType;

/**
 * Creates balance rows lazily (one per employee, leave type and year) and brings them up to date with the
 * allocations, accruals and carry-forward the employee's policy grants by today. Idempotent: safe to call on every
 * read, from the daily job and at start-up.
 */
@Service
public class EntitlementService {

    private final BalanceStore store;
    private final LedgerPoster poster;
    private final JdbcClient jdbc;
    private final OrgTime time;

    public EntitlementService(BalanceStore store, LedgerPoster poster, JdbcClient jdbc, OrgTime time) {
        this.store = store;
        this.poster = poster;
        this.jdbc = jdbc;
        this.time = time;
    }

    /** The up-to-date balance, locked for update until the current transaction ends. */
    @Transactional
    public Balance lockFor(long employeeId, LeaveType type, int year) {
        Profile profile = profile(employeeId);
        long id = store.ensureRow(employeeId, type.getId(), year, type.isRequiresBalance());
        return settle(store.lock(id), profile, rulesFor(profile).getOrDefault(type.getId(), List.of()));
    }

    /**
     * Up-to-date balances of the given leave types for one year. Rows that already hold every entry they are due
     * are returned without locking; only missing rows or entries take the write path.
     */
    @Transactional
    public List<Balance> refresh(long employeeId, int year, List<LeaveType> types) {
        Profile profile = profile(employeeId);
        Map<Long, List<PolicyRule>> rules = rulesFor(profile);
        Map<Long, Balance> current = new HashMap<>();
        Map<Long, Balance> previous = new HashMap<>();
        for (Balance balance : store.findForEmployee(employeeId, List.of(year, year - 1))) {
            (balance.year() == year ? current : previous).put(balance.leaveTypeId(), balance);
        }
        Set<String> posted = store.postedKeys(employeeId, List.of(year));
        LocalDate today = time.today();
        List<Balance> result = new ArrayList<>();
        for (LeaveType type : types) {
            List<PolicyRule> typeRules = rules.getOrDefault(type.getId(), List.of());
            Balance balance = current.get(type.getId());
            Optional<BigDecimal> previousAvailable = Optional.ofNullable(previous.get(type.getId()))
                    .filter(Balance::capped).map(Balance::available);
            boolean upToDate = balance != null && EntitlementPlanner.plan(employeeId, type.getId(), year,
                            profile.joiningDate(), today, typeRules,
                            balance.capped() ? previousAvailable : Optional.empty())
                    .stream().allMatch(entry -> posted.contains(entry.idempotencyKey()));
            if (!upToDate) {
                long id = store.ensureRow(employeeId, type.getId(), year, type.isRequiresBalance());
                balance = settle(store.lock(id), profile, typeRules);
            }
            result.add(balance);
        }
        return result;
    }

    /** Posts the entitlement entries the locked balance is missing; last year's balance is settled first. */
    private Balance settle(Balance balance, Profile profile, List<PolicyRule> rules) {
        Set<String> posted = store.postedKeys(balance.id());
        LocalDate today = time.today();
        Optional<BigDecimal> previousAvailable = Optional.empty();
        boolean carryDue = balance.capped() && today.getYear() >= balance.year()
                && !posted.contains(EntitlementPlanner.carryKey(balance.employeeId(), balance.leaveTypeId(),
                        balance.year()))
                && rules.stream().anyMatch(rule -> rule.carryForwardCap().signum() > 0);
        if (carryDue) {
            previousAvailable = store.find(balance.employeeId(), balance.leaveTypeId(), balance.year() - 1)
                    .map(last -> settle(store.lock(last.id()), profile, rules))
                    .filter(Balance::capped)
                    .map(Balance::available);
        }
        List<PlannedEntry> plan = EntitlementPlanner.plan(balance.employeeId(), balance.leaveTypeId(),
                balance.year(), profile.joiningDate(), today, rules, previousAvailable);
        for (PlannedEntry entry : plan) {
            if (!posted.contains(entry.idempotencyKey())) {
                balance = poster.post(balance, entry.type(), entry.amount(), null, null, entry.note(),
                        entry.idempotencyKey()).balance();
            }
        }
        return balance;
    }

    private Profile profile(long employeeId) {
        return jdbc.sql("SELECT joining_date, leave_policy_id FROM employee WHERE id = ?").param(employeeId)
                .query((rs, n) -> new Profile(rs.getObject("joining_date", LocalDate.class),
                        rs.getLong("leave_policy_id")))
                .optional().orElseThrow(() -> ApiException.notFound("Employee"));
    }

    private Map<Long, List<PolicyRule>> rulesFor(Profile profile) {
        Map<Long, List<PolicyRule>> rules = new HashMap<>();
        jdbc.sql("""
                        SELECT leave_type_id, annual_quota, accrual, carry_forward_cap, effective_from
                        FROM leave_policy_rule WHERE policy_id = ?""")
                .param(profile.policyId())
                .query(rs -> {
                    rules.computeIfAbsent(rs.getLong("leave_type_id"), id -> new ArrayList<>())
                            .add(new PolicyRule(rs.getBigDecimal("annual_quota"),
                                    Accrual.valueOf(rs.getString("accrual")), rs.getBigDecimal("carry_forward_cap"),
                                    rs.getObject("effective_from", LocalDate.class)));
                });
        return rules;
    }

    private record Profile(LocalDate joiningDate, long policyId) {
    }
}
