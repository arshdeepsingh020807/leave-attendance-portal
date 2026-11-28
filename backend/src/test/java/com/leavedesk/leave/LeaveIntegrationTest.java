package com.leavedesk.leave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.leavedesk.department.Department;
import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import jakarta.persistence.EntityManagerFactory;

/**
 * Shared set-up for leave integration tests: a fixed "today" (Wednesday 10 June 2026 in the organisation's zone),
 * a small team (manager, two reports, HR, an outsider), request helpers, and the ledger invariant, which is checked
 * after every test: balance columns equal the sums of their ledger entries, and pending/used equal the days of the
 * pending/approved requests they belong to.
 */
public abstract class LeaveIntegrationTest extends IntegrationTest {

    protected static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    protected static final LocalDate TODAY = LocalDate.of(2026, 6, 10);

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    protected Department engineering;
    protected Person manager;
    protected Person employee;
    protected Person teammate;
    protected Person hr;
    protected Person outsider;

    @BeforeEach
    void setUpTeam() {
        setToday(TODAY);
        engineering = data.department("ENG", "Engineering");
        manager = person(engineering, null, Role.MANAGER);
        employee = person(engineering, manager);
        teammate = person(engineering, manager);
        hr = person(data.department("PPL", "People"), null, Role.HR);
        outsider = person(engineering, null);
    }

    /** A new person whose principal is re-read after commit, so it carries the permissions of their roles. */
    protected Person person(Department department, Person manager, Role... roles) {
        Person created = data.employee(department, manager, roles);
        return new Person(created.user(), created.employee(), data.principal(created));
    }

    @AfterEach
    void ledgerStaysConsistent() {
        assertLedgerInvariant();
    }

    protected void setToday(LocalDate date) {
        clock.set(date.atTime(LocalTime.of(10, 0)).atZone(ZONE).toInstant());
    }

    protected long typeId(String code) {
        return jdbc.sql("SELECT id FROM leave_type WHERE code = ?").param(code).query(Long.class).single();
    }

    protected static String json(String template, Object... args) {
        return template.formatted(args).replace('\'', '"');
    }

    protected ResultActions submit(Person person, String code, LocalDate start, LocalDate end, String session)
            throws Exception {
        return mvc.perform(post("/api/leave-requests").with(as(person)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("{'leaveTypeId':%d,'startDate':'%s','endDate':'%s','session':'%s','reason':'Family event'}",
                        typeId(code), start, end, session)));
    }

    protected long submitted(Person person, String code, LocalDate start, LocalDate end) throws Exception {
        return submitted(person, code, start, end, "FULL_DAY");
    }

    protected long submitted(Person person, String code, LocalDate start, LocalDate end, String session)
            throws Exception {
        String body = submit(person, code, start, end, session).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    protected int version(long requestId) {
        return jdbc.sql("SELECT version FROM leave_request WHERE id = ?").param(requestId).query(Integer.class)
                .single();
    }

    protected String statusOf(long requestId) {
        return jdbc.sql("SELECT status FROM leave_request WHERE id = ?").param(requestId).query(String.class)
                .single();
    }

    protected ResultActions act(Person person, long requestId, String action, String body) throws Exception {
        return mvc.perform(post("/api/leave-requests/" + requestId + "/" + action).with(as(person)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body.replace('\'', '"')));
    }

    protected ResultActions approve(Person person, long requestId) throws Exception {
        return act(person, requestId, "approve", "{'version':" + version(requestId) + "}");
    }

    protected ResultActions reject(Person person, long requestId) throws Exception {
        return act(person, requestId, "reject", "{'remarks':'Team is short-staffed','version':"
                + version(requestId) + "}");
    }

    protected ResultActions cancel(Person person, long requestId) throws Exception {
        return act(person, requestId, "cancel", "{'version':" + version(requestId) + "}");
    }

    /** Submits and takes the request through both approval stages. */
    protected long approved(Person person, String code, LocalDate start, LocalDate end) throws Exception {
        long id = submitted(person, code, start, end);
        approve(manager, id).andExpect(status().isOk());
        approve(hr, id).andExpect(status().isOk());
        return id;
    }

    /** One balance column of the person's balance for the type and year. */
    protected BigDecimal balance(Person person, String code, int year, String column) {
        return jdbc.sql("SELECT " + column + " FROM leave_balance WHERE employee_id = ? AND leave_type_id = ? "
                        + "AND year = ?")
                .params(person.employeeId(), typeId(code), year).query(BigDecimal.class).single();
    }

    protected BigDecimal available(Person person, String code, int year) {
        return jdbc.sql("""
                        SELECT allocated + carried + adjusted - used - pending FROM leave_balance
                        WHERE employee_id = ? AND leave_type_id = ? AND year = ?""")
                .params(person.employeeId(), typeId(code), year).query(BigDecimal.class).single();
    }

    protected List<String> ledgerTypes(long requestId) {
        return jdbc.sql("SELECT entry_type FROM leave_ledger WHERE request_id = ? ORDER BY id").param(requestId)
                .query(String.class).list();
    }

    protected int notifications(Person person, String type) {
        return jdbc.sql("SELECT count(*) FROM notification WHERE user_id = ? AND type = ?")
                .params(person.userId(), type).query(Integer.class).single();
    }

    protected int auditRows(String action, long entityId) {
        return jdbc.sql("SELECT count(*) FROM audit_log WHERE action = ? AND entity_id = ?")
                .params(action, String.valueOf(entityId)).query(Integer.class).single();
    }

    protected Statistics statistics() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        return statistics;
    }

    protected void assertLedgerInvariant() {
        List<String> columnMismatches = jdbc.sql("""
                        SELECT b.id || ':' || b.allocated || '/' || b.carried || '/' || b.adjusted || '/' || b.used
                               || '/' || b.pending FROM leave_balance b
                        LEFT JOIN (SELECT balance_id,
                              sum(CASE WHEN entry_type IN ('ALLOCATION', 'ACCRUAL') THEN amount ELSE 0 END) AS allocated,
                              sum(CASE WHEN entry_type = 'CARRY_FORWARD' THEN amount ELSE 0 END) AS carried,
                              sum(CASE entry_type WHEN 'ADJUSTMENT' THEN amount WHEN 'COMP_OFF_CREDIT' THEN amount
                                                  WHEN 'EXPIRY' THEN -amount ELSE 0 END) AS adjusted,
                              sum(CASE entry_type WHEN 'DEDUCT' THEN amount WHEN 'REVERSAL' THEN -amount
                                                  ELSE 0 END) AS used,
                              sum(CASE entry_type WHEN 'RESERVE' THEN amount WHEN 'RELEASE' THEN -amount
                                                  ELSE 0 END) AS pending
                              FROM leave_ledger GROUP BY balance_id) l ON l.balance_id = b.id
                        WHERE b.allocated <> COALESCE(l.allocated, 0) OR b.carried <> COALESCE(l.carried, 0)
                           OR b.adjusted <> COALESCE(l.adjusted, 0) OR b.used <> COALESCE(l.used, 0)
                           OR b.pending <> COALESCE(l.pending, 0)""")
                .query(String.class).list();
        assertThat(columnMismatches).as("balance columns equal ledger sums").isEmpty();
        List<String> requestMismatches = jdbc.sql("""
                        SELECT b.id::text FROM leave_balance b
                        LEFT JOIN (SELECT employee_id, leave_type_id, extract(year FROM start_date)::int AS year,
                                          sum(CASE WHEN status IN ('PENDING_MANAGER', 'PENDING_HR') THEN days
                                                   ELSE 0 END) AS pending,
                                          sum(CASE WHEN status = 'APPROVED' THEN days ELSE 0 END) AS used
                                   FROM leave_request GROUP BY 1, 2, 3) r
                               ON r.employee_id = b.employee_id AND r.leave_type_id = b.leave_type_id
                              AND r.year = b.year
                        WHERE b.pending <> COALESCE(r.pending, 0) OR b.used <> COALESCE(r.used, 0)""")
                .query(String.class).list();
        assertThat(requestMismatches).as("pending and used equal the days of the requests").isEmpty();
    }
}
