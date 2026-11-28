package com.leavedesk.leave.balance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;

class BalanceIT extends LeaveIntegrationTest {

    @Autowired
    private AccrualJob accrualJob;

    private int ledgerRows() {
        return jdbc.sql("SELECT count(*) FROM leave_ledger").query(Integer.class).single();
    }

    @Test
    @Tag("REQ-LV-08")
    @Tag("REQ-LV-11")
    void myBalancesShowEveryActiveTypeAndAreCreatedOnce() throws Exception {
        mvc.perform(get("/api/leave-balances/me").with(as(employee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].leaveType.code", contains("CL", "SL", "EL", "CO", "UL")))
                .andExpect(jsonPath("$[0].year").value(2026))
                .andExpect(jsonPath("$[0].allocated").value(6.0))
                .andExpect(jsonPath("$[0].available").value(6.0))
                .andExpect(jsonPath("$[1].allocated").value(10.0))
                .andExpect(jsonPath("$[2].allocated").value(7.5))
                .andExpect(jsonPath("$[3].available").value(0.0))
                .andExpect(jsonPath("$[4].leaveType.requiresBalance").value(false))
                .andExpect(jsonPath("$[4].leaveType.paid").value(false))
                .andExpect(jsonPath("$[4].available").doesNotExist());
        int rows = ledgerRows();
        assertThat(rows).isEqualTo(6 + 1 + 6);
        mvc.perform(get("/api/leave-balances/me?year=2026").with(as(employee))).andExpect(status().isOk());
        assertThat(ledgerRows()).isEqualTo(rows);
        assertThat(jdbc.sql("SELECT count(*) FROM leave_balance").query(Integer.class).single()).isEqualTo(5);
    }

    @Test
    @Tag("REQ-LV-08")
    void entitlementIsProRatedForEmployeesWhoJoinedThisYear() throws Exception {
        Person joiner = data.person(engineering, manager, LocalDate.of(2026, 3, 15));
        mvc.perform(get("/api/leave-balances/me").with(as(data.principal(joiner))))
                .andExpect(jsonPath("$[0].allocated").value(4.0))
                .andExpect(jsonPath("$[1].allocated").value(8.0))
                .andExpect(jsonPath("$[2].allocated").value(5.0));
    }

    @Test
    @Tag("REQ-LV-08")
    void accrualContinuesMonthByMonthWithoutDuplicates() throws Exception {
        mvc.perform(get("/api/leave-balances/me").with(as(employee))).andExpect(status().isOk());
        setToday(LocalDate.of(2026, 7, 1));
        assertThat(accrualJob.run()).isZero();
        assertThat(accrualJob.run()).isZero();
        assertThat(balance(employee, "CL", 2026, "allocated")).isEqualByComparingTo("7");
        assertThat(balance(employee, "EL", 2026, "allocated")).isEqualByComparingTo("8.75");
        assertThat(balance(employee, "SL", 2026, "allocated")).isEqualByComparingTo("10");
        assertThat(jdbc.sql("SELECT count(*) FROM leave_ledger WHERE idempotency_key = ?")
                .param("accrual:" + employee.employeeId() + ":" + typeId("CL") + ":2026-07").query(Integer.class)
                .single()).isEqualTo(1);
        assertThat(balance(outsider, "CL", 2026, "allocated")).isEqualByComparingTo("7");
    }

    @Test
    @Tag("REQ-LV-08")
    void theJobSkipsInactiveEmployeesAndReportsFailuresWithoutStopping() {
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(outsider.employeeId()).update();
        accrualJob.catchUpAtStartup();
        assertThat(jdbc.sql("SELECT count(*) FROM leave_balance WHERE employee_id = ?")
                .param(outsider.employeeId()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(DISTINCT employee_id) FROM leave_balance").query(Integer.class).single())
                .isEqualTo(4);
        setToday(LocalDate.of(2101, 1, 1));
        assertThat(accrualJob.run()).isEqualTo(4);
    }

    @Test
    @Tag("REQ-LV-09")
    void unusedLeaveIsCarriedForwardUpToTheCap() throws Exception {
        mvc.perform(get("/api/leave-balances/me?year=2025").with(as(employee)))
                .andExpect(jsonPath("$[2].allocated").value(15.0));
        jdbc.sql("UPDATE leave_policy_rule SET carry_forward_cap = 10 WHERE leave_type_id = ?")
                .param(typeId("EL")).update();
        mvc.perform(get("/api/leave-balances/me").with(as(employee)))
                .andExpect(jsonPath("$[2].carried").value(10.0))
                .andExpect(jsonPath("$[2].available").value(17.5))
                .andExpect(jsonPath("$[0].carried").value(0.0));
        mvc.perform(get("/api/leave-balances/me").with(as(teammate))).andExpect(jsonPath("$[2].carried").value(0.0));
        mvc.perform(get("/api/leave-balances/me").with(as(employee))).andExpect(jsonPath("$[2].carried").value(10.0));
    }

    @Test
    @Tag("REQ-LV-09")
    void carryForwardSettlesLastYearFirstAndIgnoresEmptyBalances() throws Exception {
        setToday(LocalDate.of(2025, 3, 3));
        mvc.perform(get("/api/leave-balances/me").with(as(employee))).andExpect(status().isOk());
        setToday(TODAY);
        mvc.perform(get("/api/leave-balances/me").with(as(employee))).andExpect(jsonPath("$[2].carried").value(15.0));
        assertThat(balance(employee, "EL", 2025, "allocated")).isEqualByComparingTo("15");

        setToday(LocalDate.of(2025, 6, 2));
        mvc.perform(get("/api/leave-balances/me").with(as(teammate))).andExpect(status().isOk());
        adjust(hr, teammate, "EL", 2025, "-7.50").andExpect(status().isCreated());
        setToday(TODAY);
        mvc.perform(get("/api/leave-balances/me").with(as(teammate))).andExpect(jsonPath("$[2].carried").value(7.5));
    }

    @Test
    @Tag("REQ-RBAC-02")
    @Tag("REQ-RBAC-03")
    void otherPeoplesBalancesAreVisibleOnlyToTheirManagerAndHr() throws Exception {
        String url = "/api/leave-balances?employeeId=" + employee.employeeId();
        mvc.perform(get(url).with(as(manager))).andExpect(jsonPath("$", hasSize(5)));
        mvc.perform(get(url + "&year=2025").with(as(hr))).andExpect(jsonPath("$[0].year").value(2025));
        mvc.perform(get(url).with(as(teammate))).andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-balances?employeeId=" + outsider.employeeId()).with(as(manager)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-balances?employeeId=999999").with(as(hr))).andExpect(status().isNotFound());
        mvc.perform(get("/api/leave-balances/me?year=2028").with(as(employee))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/leave-balances/me?year=1999").with(as(employee))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/leave-balances/me")).andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("REQ-LV-07")
    void ledgerListsEveryEntryWithItsActor() throws Exception {
        long id = submitted(employee, "CL", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15));
        long balanceId = jdbc.sql("SELECT balance_id FROM leave_ledger WHERE request_id = ?").param(id)
                .query(Long.class).single();
        mvc.perform(get("/api/leave-balances/" + balanceId + "/ledger").with(as(employee)))
                .andExpect(jsonPath("$", hasSize(7)))
                .andExpect(jsonPath("$[0].entryType").value("ACCRUAL"))
                .andExpect(jsonPath("$[0].actor").doesNotExist())
                .andExpect(jsonPath("$[6].entryType").value("RESERVE"))
                .andExpect(jsonPath("$[6].requestId").value(id))
                .andExpect(jsonPath("$[6].actor.id").value(employee.employeeId()))
                .andExpect(jsonPath("$[6].amount").value(1.0));
        mvc.perform(get("/api/leave-balances/" + balanceId + "/ledger").with(as(manager))).andExpect(status().isOk());
        mvc.perform(get("/api/leave-balances/" + balanceId + "/ledger").with(as(teammate)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-balances/999999/ledger").with(as(hr))).andExpect(status().isNotFound());
    }

    private ResultActions adjust(Person actor, Person target, String code, int year, String amount) throws Exception {
        return mvc.perform(post("/api/leave-balances/adjustments").with(as(actor)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("{'employeeId':%d,'leaveTypeId':%d,'year':%d,'amount':%s,'note':'Correction'}",
                        target.employeeId(), typeId(code), year, amount)));
    }

    @Test
    @Tag("REQ-LV-10")
    @Tag("REQ-AUD-01")
    void hrAdjustsBalancesWithAReasonAuditAndNotification() throws Exception {
        adjust(hr, employee, "CL", 2026, "2.5").andExpect(status().isCreated())
                .andExpect(jsonPath("$.adjusted").value(2.5))
                .andExpect(jsonPath("$.available").value(8.5));
        adjust(hr, employee, "CL", 2026, "-8.5").andExpect(status().isCreated())
                .andExpect(jsonPath("$.available").value(0.0));
        adjust(hr, employee, "UL", 2026, "-3").andExpect(status().isCreated());
        assertThat(notifications(employee, "BALANCE_ADJUSTED")).isEqualTo(3);
        assertThat(jdbc.sql("SELECT note FROM leave_ledger WHERE entry_type = 'ADJUSTMENT' ORDER BY id LIMIT 1")
                .query(String.class).single()).isEqualTo("Correction");
        assertThat(jdbc.sql("""
                        SELECT before_data->>'available' || '>' || (after_data->>'available') FROM audit_log
                        WHERE action = 'BALANCE_ADJUSTED' AND category = 'BALANCE' ORDER BY id LIMIT 1""")
                .query(String.class).single()).isEqualTo("6.00>8.50");
    }

    @Test
    @Tag("REQ-LV-10")
    @Tag("REQ-RBAC-04")
    @Tag("REQ-RBAC-05")
    void adjustmentRules() throws Exception {
        adjust(hr, employee, "CL", 2026, "-6.01").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));
        adjust(hr, hr, "CL", 2026, "1").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL"));
        adjust(manager, employee, "CL", 2026, "1").andExpect(status().isForbidden());
        adjust(hr, employee, "CL", 2026, "0").andExpect(status().isBadRequest());
        adjust(hr, employee, "CL", 2026, "1.005").andExpect(status().isBadRequest());
        adjust(hr, employee, "CL", 2026, "366").andExpect(status().isBadRequest());
        adjust(hr, employee, "CL", 1999, "1").andExpect(status().isBadRequest());
        mvc.perform(post("/api/leave-balances/adjustments").with(as(hr)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("{'employeeId':%d,'leaveTypeId':%d,'year':2026,'amount':1,'note':'ok'}",
                                employee.employeeId(), typeId("CL"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.note").exists());
        mvc.perform(post("/api/leave-balances/adjustments").with(as(hr)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("{'employeeId':999999,'leaveTypeId':%d,'year':2026,'amount':1,'note':'Fix'}",
                                typeId("CL"))))
                .andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT count(*) FROM leave_ledger WHERE entry_type = 'ADJUSTMENT'").query(Integer.class)
                .single()).isZero();
    }
}
