package com.leavedesk.leave.balance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.balance.domain.LedgerEntryType;

/**
 * The only code that changes a balance. Each change writes one ledger row and moves the matching balance column by
 * the same amount, so the balance columns always equal the sums of their ledger entries. Callers pass a balance
 * they have locked in the current transaction.
 */
@Component
public class LedgerPoster {

    private final JdbcClient jdbc;
    private final OrgTime time;

    public LedgerPoster(JdbcClient jdbc, OrgTime time) {
        this.jdbc = jdbc;
        this.time = time;
    }

    /**
     * Posts an entry after checking it against the locked balance. When {@code idempotencyKey} was already used,
     * nothing changes and the result has no entry id.
     *
     * @throws com.leavedesk.common.error.ApiException INSUFFICIENT_BALANCE if a capped balance would go negative
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Posting post(Balance locked, LedgerEntryType type, BigDecimal amount, Long requestId, Long actorUserId,
            String note, String idempotencyKey) {
        BigDecimal scaled = amount.setScale(Balance.SCALE, RoundingMode.UNNECESSARY);
        locked.apply(type, scaled);
        Optional<Long> entryId = jdbc.sql("""
                        INSERT INTO leave_ledger (balance_id, entry_type, amount, request_id, actor_id, note,
                                                  idempotency_key, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (idempotency_key) DO NOTHING RETURNING id""")
                .params(locked.id(), type.name(), scaled, requestId, actorUserId, note, idempotencyKey,
                        time.now().atOffset(ZoneOffset.UTC))
                .query(Long.class).optional();
        if (entryId.isEmpty()) {
            return new Posting(locked, null);
        }
        String column = type.column().sqlName();
        Balance updated = jdbc.sql("UPDATE leave_balance SET " + column + " = " + column + " + ?, updated_at = ? "
                        + "WHERE id = ? RETURNING id, employee_id, leave_type_id, year, capped, allocated, carried, "
                        + "adjusted, used, pending")
                .params(type.delta(scaled), time.now().atOffset(ZoneOffset.UTC), locked.id())
                .query(BalanceStore::map).single();
        return new Posting(updated, entryId.get());
    }

    /** The balance after posting, and the new ledger entry id (null when the idempotency key was already used). */
    public record Posting(Balance balance, Long entryId) {
    }
}
