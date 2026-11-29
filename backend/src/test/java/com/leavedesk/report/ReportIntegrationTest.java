package com.leavedesk.report;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.department.Department;
import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import jakarta.persistence.EntityManagerFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fixtures for report and dashboard tests. Leave rows are written straight into the leave tables (the leave module is
 * not needed to read them), keeping each balance equal to the sum of its ledger entries.
 */
public abstract class ReportIntegrationTest extends IntegrationTest {

    protected static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    /** Keeps decimals such as 9.50 exactly as the server wrote them. */
    protected static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

    @Autowired
    protected OrgTime orgTime;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @AfterEach
    void forgetCachedZone() {
        orgTime.refresh();
    }

    protected Person person(Department department, Person manager, LocalDate joined, String first, String last,
            Role... roles) {
        Person person = data.person(department, manager, joined, roles);
        jdbc.sql("UPDATE employee SET first_name = ?, last_name = ? WHERE id = ?")
                .params(first, last, person.employeeId()).update();
        return person;
    }

    protected void leaveEmployment(Person person, LocalDate exit) {
        jdbc.sql("UPDATE employee SET status = 'INACTIVE', exit_date = ? WHERE id = ?")
                .params(exit, person.employeeId()).update();
    }

    protected static Instant ist(LocalDate date, String time) {
        return LocalDateTime.of(date, LocalTime.parse(time)).atZone(IST).toInstant();
    }

    protected void at(LocalDate date, String time) {
        clock.set(ist(date, time));
    }

    /** A stored attendance day; a null check-out leaves it open. */
    protected void record(Person person, LocalDate date, String in, String out, String status, boolean late,
            boolean early) {
        Integer worked = out == null ? null
                : (int) Duration.between(ist(date, in), ist(date, out)).toMinutes();
        jdbc.sql("""
                        INSERT INTO attendance_record (employee_id, work_date, check_in_at, check_out_at,
                                                       worked_minutes, status, late, early_departure)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(person.employeeId(), date, utc(ist(date, in)), out == null ? null : utc(ist(date, out)),
                        worked, status, late, early)
                .update();
    }

    protected void present(Person person, LocalDate... dates) {
        for (LocalDate date : dates) {
            record(person, date, "09:30", "18:30", "PRESENT", false, false);
        }
    }

    protected long leave(Person person, String type, LocalDate start, LocalDate end, String session, String days,
            String status) {
        return jdbc.sql("""
                        INSERT INTO leave_request (employee_id, leave_type_id, start_date, end_date, original_end_date,
                                                   session, days, reason, status)
                        VALUES (?, (SELECT id FROM leave_type WHERE code = ?), ?, ?, ?, ?, ?, 'Personal', ?)
                        RETURNING id""")
                .params(person.employeeId(), type, start, end, end, session, new BigDecimal(days), status)
                .query(Long.class).single();
    }

    protected void approval(long requestId, Person actor, String role, String action, String from, String to,
            String remarks, Instant at) {
        jdbc.sql("""
                        INSERT INTO leave_approval (request_id, actor_id, acting_role, action, from_status, to_status,
                                                    remarks, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(requestId, actor == null ? null : actor.userId(), role, action, from, to, remarks, utc(at))
                .update();
    }

    /** A balance row plus ledger entries whose totals equal its columns. */
    protected void balance(Person person, String type, int year, String allocated, String carried, String adjusted,
            String used, String pending) {
        long id = jdbc.sql("""
                        INSERT INTO leave_balance (employee_id, leave_type_id, year, capped, allocated, carried,
                                                   adjusted, used, pending)
                        SELECT ?, t.id, ?, t.requires_balance, ?, ?, ?, ?, ? FROM leave_type t WHERE t.code = ?
                        RETURNING id""")
                .params(person.employeeId(), year, new BigDecimal(allocated), new BigDecimal(carried),
                        new BigDecimal(adjusted), new BigDecimal(used), new BigDecimal(pending), type)
                .query(Long.class).single();
        ledger(id, "ALLOCATION", allocated);
        ledger(id, "CARRY_FORWARD", carried);
        ledger(id, "ADJUSTMENT", adjusted);
        ledger(id, "RESERVE", new BigDecimal(used).add(new BigDecimal(pending)).toPlainString());
        ledger(id, "DEDUCT", used);
    }

    private void ledger(long balanceId, String type, String amount) {
        if (new BigDecimal(amount).signum() != 0) {
            jdbc.sql("INSERT INTO leave_ledger (balance_id, entry_type, amount) VALUES (?, ?, ?)")
                    .params(balanceId, type, new BigDecimal(amount)).update();
        }
    }

    protected void holiday(LocalDate date, String name) {
        jdbc.sql("INSERT INTO holiday (holiday_date, name, type) VALUES (?, ?, 'PUBLIC')").params(date, name).update();
    }

    /** GET /api/reports/{type} as JSON, expecting 200. Parameters are name/value pairs. */
    protected JsonNode report(Person viewer, String type, String... params) throws Exception {
        String body = mvc.perform(request(type, params).with(as(viewer))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body);
    }

    protected static MockHttpServletRequestBuilder request(String type, String... params) {
        MockHttpServletRequestBuilder request = get("/api/reports/" + type);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return request;
    }

    /** Every row of the JSON preview as text, formatted like the CSV export. */
    protected static List<List<String>> rows(JsonNode report) {
        List<List<String>> rows = new ArrayList<>();
        for (JsonNode row : report.get("rows").get("items")) {
            List<String> cells = new ArrayList<>();
            for (JsonNode column : report.get("columns")) {
                cells.add(text(row.get(column.get("key").asString())));
            }
            rows.add(cells);
        }
        return rows;
    }

    protected static List<String> column(JsonNode report, String key) {
        List<String> values = new ArrayList<>();
        report.get("rows").get("items").forEach(row -> values.add(text(row.get(key))));
        return values;
    }

    /** Summary metrics as "label=value". */
    protected static List<String> summary(JsonNode report) {
        List<String> metrics = new ArrayList<>();
        report.get("summary").forEach(m -> metrics.add(m.get("label").asString() + "=" + text(m.get("value"))));
        return metrics;
    }

    protected static String text(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
        return value.isNumber() ? value.decimalValue().toPlainString() : value.asString();
    }

    /** Counts the JDBC statements Hibernate prepares while the action runs. */
    protected long statements(ThrowingRunnable action) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            action.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @FunctionalInterface
    protected interface ThrowingRunnable {
        void run() throws Exception;
    }

    protected static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
