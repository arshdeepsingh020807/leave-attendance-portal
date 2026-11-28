package com.leavedesk.leave.compoff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneOffset;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;

class CompOffIT extends LeaveIntegrationTest {

    private static final LocalDate SATURDAY = LocalDate.of(2026, 6, 6);

    @Autowired
    private CompOffService service;

    @Autowired
    private CompOffExpiryJob expiryJob;

    private void worked(Person person, LocalDate date, Integer minutes) {
        var checkIn = date.atTime(9, 0).atZone(ZONE).toInstant();
        jdbc.sql("""
                        INSERT INTO attendance_record (employee_id, work_date, check_in_at, check_out_at, worked_minutes,
                                                       status)
                        VALUES (?, ?, ?, ?, ?, ?)""")
                .params(person.employeeId(), date, checkIn.atOffset(ZoneOffset.UTC),
                        minutes == null ? null : checkIn.plusSeconds(minutes * 60L).atOffset(ZoneOffset.UTC), minutes,
                        minutes == null ? null : "WORKED_HOLIDAY")
                .update();
    }

    private ResultActions request(Person person, LocalDate date) throws Exception {
        return mvc.perform(post("/api/comp-off").with(as(person)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json("{'workDate':'%s','reason':'Release weekend'}", date)));
    }

    private long requested(Person person, LocalDate date, int minutes) throws Exception {
        worked(person, date, minutes);
        String body = request(person, date).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private int version(long id, String table) {
        return jdbc.sql("SELECT version FROM " + table + " WHERE id = ?").param(id).query(Integer.class).single();
    }

    private ResultActions review(Person actor, long id, String action, String remarks) throws Exception {
        String body = remarks == null ? "{'version':%d}".formatted(version(id, "comp_off_request"))
                : "{'remarks':'%s','version':%d}".formatted(remarks, version(id, "comp_off_request"));
        return mvc.perform(post("/api/comp-off/" + id + "/" + action).with(as(actor)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body.replace('\'', '"')));
    }

    @Test
    @Tag("REQ-LV-12")
    @Tag("REQ-ATT-11")
    @Tag("REQ-WF-07")
    void weekendWorkEarnsACreditOnceApproved() throws Exception {
        long id = requested(employee, SATURDAY, 500);
        assertThat(notifications(hr, "COMP_OFF_SUBMITTED")).isEqualTo(1);
        mvc.perform(get("/api/comp-off/queue").with(as(hr)))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].days").value(1.0))
                .andExpect(jsonPath("$.items[0].employee.department").value("Engineering"));
        review(hr, id, "approve", "Thanks").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.expiresOn").value("2026-09-04"))
                .andExpect(jsonPath("$.reviewRemarks").value("Thanks"));
        assertThat(balance(employee, "CO", 2026, "adjusted")).isEqualByComparingTo("1");
        assertThat(notifications(employee, "COMP_OFF_REVIEWED")).isEqualTo(1);
        assertThat(auditRows("COMP_OFF_APPROVED", id)).isEqualTo(1);
        mvc.perform(get("/api/comp-off/mine").with(as(employee))).andExpect(jsonPath("$.totalItems").value(1));
        submitted(employee, "CO", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15));
        review(hr, id, "approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        mvc.perform(get("/api/comp-off/queue").with(as(hr))).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    @Tag("REQ-LV-12")
    void holidayWorkAndHalfDaysCount() throws Exception {
        jdbc.sql("INSERT INTO holiday (holiday_date, name, type) VALUES ('2026-06-03', 'Founders day', 'PUBLIC')")
                .update();
        requested(employee, LocalDate.of(2026, 6, 3), 300);
        assertThat(jdbc.sql("SELECT days FROM comp_off_request").query(java.math.BigDecimal.class).single())
                .isEqualByComparingTo("0.5");
    }

    @Test
    @Tag("REQ-LV-12")
    @Tag("REQ-ATT-11")
    void requestsNeedCompletedWorkOnAClosedDayWithinTheWindow() throws Exception {
        worked(employee, LocalDate.of(2026, 6, 8), 500);
        request(employee, LocalDate.of(2026, 6, 8)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Comp-off is earned only for work on a weekend or a holiday."));
        request(employee, SATURDAY).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("There is no completed attendance record for 2026-06-06."));
        worked(employee, SATURDAY.plusDays(1), null);
        request(employee, SATURDAY.plusDays(1)).andExpect(status().isUnprocessableContent());
        worked(teammate, SATURDAY, 100);
        request(teammate, SATURDAY).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("at least 240")));
        request(employee, TODAY.plusDays(3)).andExpect(status().isUnprocessableContent());
        request(employee, TODAY.minusDays(31)).andExpect(status().isUnprocessableContent());
        mvc.perform(post("/api/comp-off").with(as(employee)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isBadRequest());
        jdbc.sql("UPDATE leave_type SET active = FALSE WHERE comp_off").update();
        worked(outsider, SATURDAY, 500);
        request(outsider, SATURDAY).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Comp-off is not offered by the organisation."));
    }

    @Test
    @Tag("REQ-LV-12")
    void oneActiveRequestPerDate() throws Exception {
        long id = requested(employee, SATURDAY, 500);
        request(employee, SATURDAY).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"));
        review(employee, id, "cancel", null).andExpect(status().isOk()).andExpect(jsonPath("$.status")
                .value("CANCELLED"));
        request(employee, SATURDAY).andExpect(status().isCreated());
    }

    @Test
    @Tag("REQ-RBAC-04")
    @Tag("REQ-RBAC-05")
    void reviewRules() throws Exception {
        Person hrPerson = person(engineering, manager, com.leavedesk.user.Role.HR);
        long own = requested(hrPerson, SATURDAY, 500);
        review(hrPerson, own, "approve", null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL"));
        mvc.perform(get("/api/comp-off/queue").with(as(hrPerson))).andExpect(jsonPath("$.totalItems").value(0));
        long id = requested(employee, SATURDAY, 500);
        review(manager, id, "approve", null).andExpect(status().isForbidden());
        mvc.perform(get("/api/comp-off/queue").with(as(employee))).andExpect(status().isForbidden());
        review(teammate, id, "cancel", null).andExpect(status().isForbidden());
        mvc.perform(post("/api/comp-off/" + id + "/approve").with(as(hr)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":9}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        review(hr, id, "reject", null).andExpect(status().isBadRequest());
        review(hr, id, "reject", "No overtime approved").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        review(employee, id, "cancel", null).andExpect(status().isConflict());
        mvc.perform(post("/api/comp-off/424242/approve").with(as(hr)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}")).andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT count(*) FROM leave_ledger WHERE entry_type = 'COMP_OFF_CREDIT'")
                .query(Integer.class).single()).isZero();
    }

    @Test
    @Tag("REQ-LV-12")
    void unusedCreditsExpireOnceAndNeverBeyondTheAvailableBalance() throws Exception {
        long full = requested(employee, SATURDAY, 500);
        long partly = requested(teammate, SATURDAY, 500);
        long used = requested(outsider, SATURDAY, 500);
        for (long id : new long[] {full, partly, used}) {
            review(hr, id, "approve", null).andExpect(status().isOk());
        }
        submitted(teammate, "CO", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15), "FIRST_HALF");
        jdbc.sql("UPDATE employee SET manager_id = ? WHERE id = ?").params(manager.employeeId(),
                outsider.employeeId()).update();
        approved(outsider, "CO", LocalDate.of(2026, 6, 16), LocalDate.of(2026, 6, 16));

        setToday(LocalDate.of(2026, 9, 4));
        assertThat(service.expireCredits()).isZero();
        setToday(LocalDate.of(2026, 9, 5));
        expiryJob.expire();
        assertThat(service.expireCredits()).isZero();
        assertThat(balance(employee, "CO", 2026, "adjusted")).isEqualByComparingTo("0");
        assertThat(available(teammate, "CO", 2026)).isEqualByComparingTo("0");
        assertThat(balance(outsider, "CO", 2026, "adjusted")).isEqualByComparingTo("1");
        assertThat(jdbc.sql("SELECT count(*) FROM comp_off_request WHERE expired").query(Integer.class).single())
                .isEqualTo(3);
        assertThat(notifications(employee, "COMP_OFF_EXPIRED")).isEqualTo(1);
        assertThat(notifications(outsider, "COMP_OFF_EXPIRED")).isZero();
    }
}
