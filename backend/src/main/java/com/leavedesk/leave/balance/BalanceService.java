package com.leavedesk.leave.balance;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AccessPolicy;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.leave.balance.BalanceDtos.Actor;
import com.leavedesk.leave.balance.BalanceDtos.AdjustmentRequest;
import com.leavedesk.leave.balance.BalanceDtos.BalanceResponse;
import com.leavedesk.leave.balance.BalanceDtos.LedgerEntry;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.balance.domain.LedgerEntryType;
import com.leavedesk.leave.type.LeaveType;
import com.leavedesk.leave.type.LeaveTypeRepository;
import com.leavedesk.notification.NotificationService;
import com.leavedesk.notification.NotificationType;

/**
 * Balance views and HR adjustments. Reading balances brings them up to date first (lazy creation plus any
 * allocation or accrual that is due), which is why the read methods run in a writing transaction.
 */
@Service
public class BalanceService {

    private final EntitlementService entitlements;
    private final BalanceStore store;
    private final LedgerPoster poster;
    private final LeaveTypeRepository types;
    private final AccessPolicy access;
    private final AuditService audit;
    private final NotificationService notifications;
    private final JdbcClient jdbc;
    private final OrgTime time;

    public BalanceService(EntitlementService entitlements, BalanceStore store, LedgerPoster poster,
            LeaveTypeRepository types, AccessPolicy access, AuditService audit, NotificationService notifications,
            JdbcClient jdbc, OrgTime time) {
        this.entitlements = entitlements;
        this.store = store;
        this.poster = poster;
        this.types = types;
        this.access = access;
        this.audit = audit;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.time = time;
    }

    /** Balances of every active leave type for the year (default: the current year). */
    @Transactional
    public List<BalanceResponse> balances(AuthenticatedUser user, long employeeId, Integer year) {
        access.requireViewLeaveOf(user, employeeId);
        int selected = year == null ? time.today().getYear() : year;
        if (selected < 2000 || selected > time.today().getYear() + 1) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "Choose a year from 2000 to " + (time.today().getYear() + 1) + ".");
        }
        List<LeaveType> active = types.findByActiveTrueOrderBySortOrderAscNameAsc();
        List<Balance> balances = entitlements.refresh(employeeId, selected, active);
        return IntStream.range(0, active.size())
                .mapToObj(i -> BalanceResponse.of(active.get(i), balances.get(i))).toList();
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> ledger(AuthenticatedUser user, long balanceId) {
        Balance balance = store.findById(balanceId).orElseThrow(() -> ApiException.notFound("Balance"));
        access.requireViewLeaveOf(user, balance.employeeId());
        return jdbc.sql("""
                        SELECT l.id, l.entry_type, l.amount, l.request_id, e.id AS actor_id,
                               e.first_name || ' ' || e.last_name AS actor_name, l.note, l.created_at
                        FROM leave_ledger l LEFT JOIN employee e ON e.user_id = l.actor_id
                        WHERE l.balance_id = ? ORDER BY l.created_at, l.id""")
                .param(balanceId)
                .query((rs, n) -> new LedgerEntry(rs.getLong("id"), LedgerEntryType.valueOf(rs.getString("entry_type")),
                        rs.getBigDecimal("amount"), rs.getObject("request_id", Long.class),
                        rs.getObject("actor_id") == null ? null
                                : new Actor(rs.getLong("actor_id"), rs.getString("actor_name")),
                        rs.getString("note"), rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    @Transactional
    public BalanceResponse adjust(AuthenticatedUser user, AdjustmentRequest body) {
        if (body.employeeId() == user.employeeId()) {
            throw new ApiException(ErrorCode.SELF_APPROVAL, "You cannot adjust your own balance.");
        }
        if (body.amount().signum() == 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The adjustment cannot be zero.");
        }
        LeaveType type = types.findById(body.leaveTypeId()).orElseThrow(() -> ApiException.notFound("Leave type"));
        long userId = jdbc.sql("SELECT user_id FROM employee WHERE id = ?").param(body.employeeId())
                .query(Long.class).optional().orElseThrow(() -> ApiException.notFound("Employee"));
        Balance before = entitlements.lockFor(body.employeeId(), type, body.year());
        if (!before.covers(body.amount().negate())) {
            throw new ApiException(ErrorCode.INSUFFICIENT_BALANCE, "Only " + before.available() + " days of "
                    + type.getName() + " are available, so the balance cannot be reduced by "
                    + body.amount().negate() + ".");
        }
        String note = body.note().trim();
        LedgerPoster.Posting posting = poster.post(before, LedgerEntryType.ADJUSTMENT, body.amount(), null,
                user.userId(), note, null);
        Balance after = posting.balance();
        audit.record(AuditCategory.BALANCE, "BALANCE_ADJUSTED", "LeaveBalance", after.id(),
                "Adjusted " + type.getName() + " " + body.year() + " by " + body.amount() + ": " + note,
                state(before), state(after));
        String change = body.amount().signum() > 0 ? "added " + body.amount() : "removed " + body.amount().negate();
        notifications.notify(userId, NotificationType.BALANCE_ADJUSTED, "Leave balance adjusted",
                "HR " + change + " days of " + type.getName() + " for " + body.year() + ": " + note, "/leave/balances",
                "balance:" + after.id() + ":ADJUSTMENT-" + posting.entryId() + ":" + userId);
        return BalanceResponse.of(type, after);
    }

    private static Map<String, Object> state(Balance balance) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("allocated", balance.allocated());
        state.put("carried", balance.carried());
        state.put("adjusted", balance.adjusted());
        state.put("used", balance.used());
        state.put("pending", balance.pending());
        BigDecimal available = balance.availableOrNull();
        state.put("available", available == null ? "unlimited" : available);
        return state;
    }
}
