package com.leavedesk.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;

class HolidayIT extends LeaveIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    @Autowired
    private HolidayReminderJob reminders;

    private ResultActions create(Person actor, LocalDate date, String name) throws Exception {
        return mvc.perform(post("/api/holidays").with(as(actor)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json("{'date':'%s','name':'%s','type':'PUBLIC','description':'Office closed'}", date, name)));
    }

    private long created(LocalDate date, String name) throws Exception {
        String body = create(hr, date, name).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions move(long id, LocalDate date, int version) throws Exception {
        return mvc.perform(put("/api/holidays/" + id).with(as(hr)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json("{'date':'%s','name':'Moved day','type':'ORGANIZATIONAL','version':%d}", date, version)));
    }

    private ResultActions remove(long id, int version) throws Exception {
        return mvc.perform(delete("/api/holidays/" + id + "?version=" + version).with(as(hr)).with(csrf()));
    }

    private BigDecimal days(long requestId) {
        return jdbc.sql("SELECT days FROM leave_request WHERE id = ?").param(requestId).query(BigDecimal.class)
                .single();
    }

    @Test
    @Tag("REQ-CAL-01")
    @Tag("REQ-AUD-01")
    void hrManagesHolidaysAndEveryoneCanListThem() throws Exception {
        long id = created(MONDAY, "Founders day");
        created(LocalDate.of(2027, 1, 26), "Republic day");
        mvc.perform(get("/api/holidays").with(as(employee)))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Founders day"))
                .andExpect(jsonPath("$[0].type").value("PUBLIC"))
                .andExpect(jsonPath("$[0].version").value(0));
        mvc.perform(get("/api/holidays?year=2027").with(as(employee))).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/holidays?year=1990").with(as(employee))).andExpect(status().isBadRequest());
        move(id, MONDAY.plusDays(1), 0).andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-06-16"))
                .andExpect(jsonPath("$.type").value("ORGANIZATIONAL"));
        move(id, MONDAY.plusDays(1), 0).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
        remove(id, 0).andExpect(status().isConflict());
        remove(id, 1).andExpect(status().isNoContent());
        remove(id, 1).andExpect(status().isNotFound());
        assertThat(auditRows("HOLIDAY_CREATED", id)).isEqualTo(1);
        assertThat(auditRows("HOLIDAY_UPDATED", id)).isEqualTo(1);
        assertThat(auditRows("HOLIDAY_DELETED", id)).isEqualTo(1);
    }

    @Test
    @Tag("REQ-CAL-01")
    @Tag("REQ-RBAC-05")
    void holidayRulesAndPermissions() throws Exception {
        long id = created(MONDAY, "Founders day");
        long other = created(MONDAY.plusDays(1), "Second day");
        create(hr, MONDAY, "Clash").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"));
        move(other, MONDAY, 0).andExpect(status().isConflict());
        move(other, MONDAY.plusDays(1), 0).andExpect(status().isOk());
        create(employee, MONDAY.plusDays(2), "Mine").andExpect(status().isForbidden());
        create(manager, MONDAY.plusDays(2), "Mine").andExpect(status().isForbidden());
        mvc.perform(delete("/api/holidays/" + id + "?version=0").with(as(employee)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/holidays").with(as(hr)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.date").exists());
        mvc.perform(get("/api/holidays")).andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("REQ-LV-15")
    @Tag("REQ-WF-07")
    void addingAHolidayRepricesPendingAndApprovedFutureLeave() throws Exception {
        long pending = submitted(employee, "CL", MONDAY, MONDAY.plusDays(2));
        long approved = approved(teammate, "EL", MONDAY, MONDAY.plusDays(4));
        created(MONDAY.plusDays(1), "Founders day");
        assertThat(days(pending)).isEqualByComparingTo("2");
        assertThat(days(approved)).isEqualByComparingTo("4");
        assertThat(ledgerTypes(pending)).containsExactly("RESERVE", "RELEASE");
        assertThat(ledgerTypes(approved)).containsExactly("RESERVE", "RELEASE", "DEDUCT", "REVERSAL");
        assertThat(balance(employee, "CL", 2026, "pending")).isEqualByComparingTo("2");
        assertThat(notifications(employee, "LEAVE_UPDATED")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT acting_role || ':' || remarks FROM leave_approval WHERE action = 'REQUOTE' "
                + "AND request_id = ?").param(pending).query(String.class).single())
                .startsWith("SYSTEM:Holiday Founders day added on 2026-06-16");
        assertThat(jdbc.sql("SELECT actor_id FROM leave_approval WHERE action = 'REQUOTE' AND request_id = ?")
                .param(pending).query(Long.class).single()).isEqualTo(hr.userId());
    }

    @Test
    @Tag("REQ-LV-15")
    void removingAndMovingHolidaysChargesTheDaysAgain() throws Exception {
        long id = created(MONDAY.plusDays(1), "Founders day");
        long pending = submitted(employee, "CL", MONDAY, MONDAY.plusDays(2));
        long approved = approved(teammate, "EL", MONDAY, MONDAY.plusDays(4));
        assertThat(days(pending)).isEqualByComparingTo("2");
        move(id, MONDAY.plusDays(14), 0).andExpect(status().isOk());
        assertThat(days(pending)).isEqualByComparingTo("3");
        assertThat(days(approved)).isEqualByComparingTo("5");
        assertThat(ledgerTypes(pending)).containsExactly("RESERVE", "RESERVE");
        assertThat(ledgerTypes(approved)).containsExactly("RESERVE", "RELEASE", "DEDUCT", "DEDUCT");
        move(id, MONDAY.plusDays(2), 1).andExpect(status().isOk());
        remove(id, 2).andExpect(status().isNoContent());
        assertThat(days(pending)).isEqualByComparingTo("3");
        assertThat(notifications(employee, "LEAVE_UPDATED")).isEqualTo(3);
    }

    @Test
    @Tag("REQ-LV-15")
    void aRequestLeftWithoutWorkingDaysIsCancelled() throws Exception {
        long single = submitted(employee, "CL", MONDAY.plusDays(3), MONDAY.plusDays(3));
        created(MONDAY.plusDays(3), "Founders day");
        assertThat(statusOf(single)).isEqualTo("CANCELLED");
        assertThat(ledgerTypes(single)).containsExactly("RESERVE", "RELEASE");
        assertThat(notifications(employee, "LEAVE_CANCELLED")).isEqualTo(1);
        assertThat(notifications(manager, "LEAVE_CANCELLED")).isEqualTo(1);
    }

    @Test
    @Tag("REQ-LV-15")
    void pastLeaveAndDisabledRecalculationAreLeftAlone() throws Exception {
        long started = approved(employee, "SL", TODAY.minusDays(2), TODAY.plusDays(1));
        created(TODAY.minusDays(1), "Past day");
        assertThat(days(started)).isEqualByComparingTo("4");
        long future = submitted(teammate, "CL", MONDAY, MONDAY.plusDays(1));
        jdbc.sql("UPDATE org_setting SET recalc_on_holiday_change = FALSE").update();
        created(MONDAY, "Founders day");
        assertThat(days(future)).isEqualByComparingTo("2");
        assertThat(jdbc.sql("SELECT count(*) FROM leave_approval WHERE action = 'REQUOTE'").query(Integer.class)
                .single()).isZero();
    }

    @Test
    @Tag("REQ-LV-15")
    @Tag("REQ-LV-06")
    void aChangeThatWouldOverdrawABalanceIsRefused() throws Exception {
        long id = created(MONDAY.plusDays(2), "Founders day");
        submitted(employee, "CL", MONDAY, MONDAY.plusDays(3));
        submitted(employee, "CL", MONDAY.plusDays(7), MONDAY.plusDays(9));
        remove(id, 0).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));
        assertThat(jdbc.sql("SELECT count(*) FROM holiday").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    @Tag("REQ-CAL-03")
    @Tag("REQ-NOT-02")
    void activeUsersAreRemindedOnceAboutHolidaysInTheWindow() throws Exception {
        long soon = created(TODAY.plusDays(1), "Tomorrow day");
        created(TODAY.plusDays(3), "Weekend festival");
        created(TODAY.plusDays(4), "Too far");
        data.deactivate(outsider);
        reminders.remind();
        reminders.remind();
        assertThat(notifications(employee, "HOLIDAY_UPCOMING")).isEqualTo(2);
        assertThat(notifications(outsider, "HOLIDAY_UPCOMING")).isZero();
        assertThat(jdbc.sql("SELECT body FROM notification WHERE dedupe_key = ?")
                .param("holiday:" + soon + ":" + employee.userId()).query(String.class).single())
                .isEqualTo("Tomorrow day is tomorrow.");
        assertThat(jdbc.sql("SELECT body FROM notification WHERE type = 'HOLIDAY_UPCOMING' AND body LIKE 'Weekend%' "
                + "LIMIT 1").query(String.class).single()).isEqualTo("Weekend festival is on Saturday, 13 June 2026.");
        jdbc.sql("UPDATE org_setting SET holiday_reminder_days = 0").update();
        jdbc.sql("DELETE FROM notification").update();
        reminders.remind();
        assertThat(notifications(employee, "HOLIDAY_UPCOMING")).isZero();
    }
}
