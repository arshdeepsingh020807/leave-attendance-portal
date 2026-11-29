package com.leavedesk.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.leavedesk.auth.Sessions;
import com.leavedesk.common.security.AppUserDetailsService;
import com.leavedesk.common.testsupport.DatabaseResetter;
import com.leavedesk.leave.balance.domain.LedgerEntryType;
import com.leavedesk.support.IntegrationTest;

class DemoSeederIT extends IntegrationTest {

    private static final String PASSWORD = "Presentation-Day-2026";
    private static final List<String> ACCOUNTS = List.of("admin", "hr", "hr2", "manager", "employee");
    /** Tables whose row counts must not change when the seeder runs again. */
    private static final List<String> TABLES = List.of("app_user", "employee", "department", "holiday",
            "leave_request", "leave_approval", "leave_ledger", "leave_balance", "attendance_record",
            "attendance_correction", "comp_off_request", "notification", "audit_log");

    @Autowired
    private DemoSeeder seeder;

    @Autowired
    private AppUserDetailsService principals;

    @Autowired
    private DatabaseResetter resetter;

    private long count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    private Map<String, Long> tableCounts() {
        return TABLES.stream().collect(Collectors.toMap(t -> t,
                t -> count("SELECT count(*) FROM " + t)));
    }

    @Test
    void seedsACoherentOrganisationOnceInTheMiddleOfTheYear() throws Exception {
        clock.set(Instant.parse("2026-11-25T04:30:00Z"));
        assertThat(seeder.seed(PASSWORD)).isTrue();

        assertThat(jdbc.sql("SELECT name || ' | ' || timezone FROM org_setting").query(String.class).single())
                .isEqualTo("Meridian Systems Pvt. Ltd. | Asia/Kolkata");
        assertThat(count("SELECT count(*) FROM department WHERE head_employee_id IS NOT NULL")).isEqualTo(5);
        assertThat(count("SELECT count(*) FROM employee")).isEqualTo(40);
        assertThat(count("SELECT count(*) FROM employee WHERE status = 'INACTIVE' AND exit_date IS NOT NULL"))
                .isEqualTo(1);
        assertThat(jdbc.sql("""
                        SELECT role_code || '=' || count(*) FROM user_role GROUP BY role_code ORDER BY role_code""")
                .query(String.class).list()).containsExactly("ADMIN=1", "EMPLOYEE=40", "HR=2", "MANAGER=6");
        assertThat(count("""
                        SELECT count(*) FROM employee e JOIN app_user u ON u.id = e.user_id
                        WHERE u.email = 'employee@meridian.example'
                          AND e.manager_id = (SELECT e2.id FROM employee e2 JOIN app_user u2 ON u2.id = e2.user_id
                                              WHERE u2.email = 'manager@meridian.example')""")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM employee WHERE joining_date >= DATE '2026-01-01'")).isEqualTo(5);

        for (String account : ACCOUNTS) {
            assertThat(Sessions.canSignIn(mvc, account + "@meridian.example", PASSWORD)).as(account).isTrue();
        }
        assertThat(Sessions.canSignIn(mvc, "nikhil.saxena@meridian.example", PASSWORD)).isFalse();

        assertLedgerMatchesBalances();
        assertThat(count("SELECT count(*) FROM leave_ledger WHERE entry_type = 'ADJUSTMENT' AND note LIKE "
                + "'Long-service award%'")).isEqualTo(1);
        assertThat(jdbc.sql("""
                        SELECT b.allocated FROM leave_balance b JOIN leave_type t ON t.id = b.leave_type_id
                        JOIN employee e ON e.id = b.employee_id
                        WHERE t.code = 'SL' AND e.employee_code = 'MSP-3014' AND b.year = 2026""")
                .query(BigDecimal.class).single()).isLessThan(new BigDecimal("10.00"));

        assertThat(jdbc.sql("SELECT status || '=' || count(*) FROM leave_request GROUP BY status ORDER BY status")
                .query(String.class).list()).containsExactly("APPROVED=21", "CANCELLED=2", "PENDING_HR=5",
                        "PENDING_MANAGER=3", "REJECTED_BY_MANAGER=1");
        assertThat(count("SELECT count(*) FROM leave_request WHERE session <> 'FULL_DAY'")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM leave_approval WHERE acting_role = 'ADMIN_AS_HR'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM leave_approval WHERE action = 'REJECT' AND remarks IS NOT NULL"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM leave_approval WHERE created_at > ?", clock.instant()
                .atOffset(ZoneOffset.UTC))).isZero();
        assertThat(count("""
                        SELECT count(*) FROM leave_request r JOIN leave_type t ON t.id = r.leave_type_id
                        WHERE t.code = 'SL' AND r.status = 'APPROVED' AND r.start_date < DATE '2026-11-25'
                          AND (r.submitted_at AT TIME ZONE 'Asia/Kolkata')::date > r.end_date""")).isEqualTo(6);

        var manager = principals.loadUserByUsername("manager@meridian.example");
        mvc.perform(get("/api/approvals/queue").with(as(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3))
                .andExpect(jsonPath("$.items[*].overlaps[*].employeeName",
                        Matchers.hasItems("Divya Menon", "Sneha Joshi")));
        mvc.perform(get("/api/approvals/queue").with(as(principals.loadUserByUsername("hr@meridian.example"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(5))
                .andExpect(jsonPath("$.items[*].stage", Matchers.everyItem(Matchers.is("HR"))));

        assertThat(count("SELECT count(*) FROM attendance_record")).isBetween(2000L, 3000L);
        assertThat(count("SELECT count(*) FROM attendance_record WHERE work_date >= DATE '2026-11-25'")).isZero();
        assertThat(count("SELECT count(*) FROM attendance_record WHERE check_out_at IS NULL")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM attendance_record WHERE late")).isBetween(60L, 250L);
        assertThat(count("SELECT count(*) FROM attendance_record WHERE early_departure")).isPositive();
        assertThat(jdbc.sql("SELECT DISTINCT status FROM attendance_record WHERE status IS NOT NULL")
                .query(String.class).list())
                .containsExactlyInAnyOrder("PRESENT", "HALF_DAY", "SHORT_DAY", "WORKED_HOLIDAY");
        assertThat(count("""
                        SELECT count(*) FROM attendance_record a JOIN leave_request r ON r.employee_id = a.employee_id
                        WHERE r.status = 'APPROVED' AND r.session = 'FULL_DAY'
                          AND a.work_date BETWEEN r.start_date AND r.end_date""")).isZero();
        assertThat(count("SELECT count(*) FROM comp_off_request WHERE status = 'APPROVED'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM attendance_correction WHERE status = 'PENDING'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM holiday")).isEqualTo(16);
        assertThat(count("""
                        SELECT count(*) FROM notification n JOIN app_user u ON u.id = n.user_id
                        WHERE u.email = 'manager@meridian.example' AND n.read_at IS NULL""")).isPositive();
        assertThat(count("SELECT count(*) FROM audit_log WHERE actor_label = 'admin@meridian.example'"))
                .isPositive();

        Map<String, Long> before = tableCounts();
        assertThat(seeder.seed(PASSWORD)).isFalse();
        assertThat(tableCounts()).isEqualTo(before);
    }

    @Test
    void handlesAYearBoundaryWithCarryForwardAndLastYearsHistory() {
        clock.set(Instant.parse("2027-01-13T04:30:00Z"));
        assertThat(seeder.seed(PASSWORD)).isTrue();

        assertLedgerMatchesBalances();
        assertThat(count("SELECT count(*) FROM leave_request WHERE start_date < DATE '2027-01-01'")).isPositive();
        assertThat(count("SELECT count(*) FROM leave_request WHERE extract(year FROM start_date) "
                + "<> extract(year FROM end_date)")).isZero();
        assertThat(count("SELECT count(*) FROM leave_ledger WHERE entry_type = 'CARRY_FORWARD'")).isPositive();
        assertThat(count("SELECT count(DISTINCT extract(year FROM holiday_date)) FROM holiday")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM leave_request WHERE status = 'PENDING_MANAGER'")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM leave_request WHERE status = 'PENDING_HR'")).isEqualTo(5);
    }

    @Test
    void theSameDateAlwaysProducesTheSameAttendance() {
        clock.set(Instant.parse("2026-11-25T04:30:00Z"));
        seeder.seed(PASSWORD);
        String first = attendanceFingerprint();
        resetter.reset();
        clock.set(Instant.parse("2026-11-25T04:30:00Z"));
        seeder.seed(PASSWORD);
        assertThat(attendanceFingerprint()).isEqualTo(first);
    }

    @Test
    void refusesAMissingOrWeakPasswordWithoutRevealingIt() {
        assertThatThrownBy(() -> seeder.seed(null)).isInstanceOf(IllegalStateException.class)
                .hasMessage("DEMO_PASSWORD must be set when APP_SEED_DEMO is true.");
        assertThatThrownBy(() -> seeder.seed("  ")).isInstanceOf(IllegalStateException.class)
                .hasMessage("DEMO_PASSWORD must be set when APP_SEED_DEMO is true.");
        assertThatThrownBy(() -> seeder.seed("password")).isInstanceOf(IllegalStateException.class)
                .hasMessage("DEMO_PASSWORD breaks the password policy for admin@meridian.example: "
                        + "Use at least 12 characters.");
        assertThatThrownBy(() -> seeder.seed("Manager-Pass-2026")).isInstanceOf(IllegalStateException.class)
                .hasMessage("DEMO_PASSWORD breaks the password policy for manager@meridian.example: "
                        + "Do not include the part of your email address before the @.");
        assertThat(count("SELECT count(*) FROM app_user")).isZero();
        assertThat(jdbc.sql("SELECT name FROM org_setting").query(String.class).single()).isEqualTo("LeaveDesk");
    }

    @Test
    void theStartupListenerDoesNothingUnlessEnabled() {
        seeder.onReady();
        assertThat(count("SELECT count(*) FROM app_user")).isZero();
    }

    /** Every balance column equals the signed sum of the ledger entries that move it. */
    private void assertLedgerMatchesBalances() {
        StringBuilder sum = new StringBuilder();
        for (LedgerEntryType.BalanceColumn column : LedgerEntryType.BalanceColumn.values()) {
            StringBuilder cases = new StringBuilder();
            for (LedgerEntryType type : LedgerEntryType.values()) {
                if (type.column() == column) {
                    cases.append(" WHEN '").append(type.name()).append("' THEN ")
                            .append(type.delta(BigDecimal.ONE).intValue()).append(" * l.amount");
                }
            }
            sum.append(" OR b.").append(column.sqlName()).append(" <> (SELECT COALESCE(sum(CASE l.entry_type")
                    .append(cases).append(" ELSE 0 END), 0) FROM leave_ledger l WHERE l.balance_id = b.id)");
        }
        assertThat(count("SELECT count(*) FROM leave_balance")).isPositive();
        assertThat(count("SELECT count(*) FROM leave_balance b WHERE FALSE" + sum)).isZero();
    }

    private String attendanceFingerprint() {
        return jdbc.sql("""
                        SELECT md5(string_agg(e.employee_code || a.work_date || a.check_in_at
                                                  || coalesce(a.check_out_at::text, '-') || coalesce(a.status, '-'),
                                              ',' ORDER BY e.employee_code, a.work_date))
                        FROM attendance_record a JOIN employee e ON e.id = a.employee_id""")
                .query(String.class).single();
    }
}
