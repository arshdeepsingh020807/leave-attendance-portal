package com.leavedesk.leave.balance;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.leavedesk.leave.balance.domain.Balance;

/**
 * Plain SQL access to balance rows. Balances are read and locked with explicit statements (not through a JPA
 * persistence context) so a row locked with {@code FOR UPDATE} always reflects the latest committed values.
 */
@Repository
public class BalanceStore {

    private static final String COLUMNS = """
            id, employee_id, leave_type_id, year, capped, allocated, carried, adjusted, used, pending""";

    private final JdbcClient jdbc;

    public BalanceStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Creates the row if it does not exist yet (safe under concurrency) and returns its id. */
    public long ensureRow(long employeeId, long leaveTypeId, int year, boolean capped) {
        jdbc.sql("""
                        INSERT INTO leave_balance (employee_id, leave_type_id, year, capped) VALUES (?, ?, ?, ?)
                        ON CONFLICT (employee_id, leave_type_id, year) DO NOTHING""")
                .params(employeeId, leaveTypeId, year, capped).update();
        return jdbc.sql("SELECT id FROM leave_balance WHERE employee_id = ? AND leave_type_id = ? AND year = ?")
                .params(employeeId, leaveTypeId, year).query(Long.class).single();
    }

    public Balance lock(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM leave_balance WHERE id = ? FOR UPDATE")
                .param(id).query(BalanceStore::map).single();
    }

    public Optional<Balance> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM leave_balance WHERE id = ?").param(id)
                .query(BalanceStore::map).optional();
    }

    public Optional<Balance> find(long employeeId, long leaveTypeId, int year) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM leave_balance WHERE employee_id = ? AND leave_type_id = ? "
                        + "AND year = ?")
                .params(employeeId, leaveTypeId, year).query(BalanceStore::map).optional();
    }

    public List<Balance> findForEmployee(long employeeId, Collection<Integer> years) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM leave_balance WHERE employee_id = :employee AND year IN (:years)")
                .param("employee", employeeId).param("years", years).query(BalanceStore::map).list();
    }

    public Set<String> postedKeys(long balanceId) {
        return new HashSet<>(jdbc.sql("""
                        SELECT idempotency_key FROM leave_ledger
                        WHERE balance_id = ? AND idempotency_key IS NOT NULL""")
                .param(balanceId).query(String.class).list());
    }

    public Set<String> postedKeys(long employeeId, Collection<Integer> years) {
        return new HashSet<>(jdbc.sql("""
                        SELECT l.idempotency_key FROM leave_ledger l JOIN leave_balance b ON b.id = l.balance_id
                        WHERE b.employee_id = :employee AND b.year IN (:years) AND l.idempotency_key IS NOT NULL""")
                .param("employee", employeeId).param("years", years).query(String.class).list());
    }

    static Balance map(ResultSet rs, int row) throws SQLException {
        return new Balance(rs.getLong("id"), rs.getLong("employee_id"), rs.getLong("leave_type_id"),
                rs.getInt("year"), rs.getBoolean("capped"), rs.getBigDecimal("allocated"),
                rs.getBigDecimal("carried"), rs.getBigDecimal("adjusted"), rs.getBigDecimal("used"),
                rs.getBigDecimal("pending"));
    }
}
