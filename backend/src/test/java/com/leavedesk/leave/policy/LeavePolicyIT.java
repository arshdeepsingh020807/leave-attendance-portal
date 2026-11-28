package com.leavedesk.leave.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.leave.balance.AccrualJob;
import com.leavedesk.support.TestData.Person;

@Tag("REQ-LV-02")
class LeavePolicyIT extends LeaveIntegrationTest {

    @Autowired
    private AccrualJob accrualJob;

    private long defaultPolicy() {
        return jdbc.sql("SELECT id FROM leave_policy WHERE is_default").query(Long.class).single();
    }

    private ResultActions send(Person actor, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
            request, String body) throws Exception {
        return mvc.perform(request.with(as(actor)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace('\'', '"')));
    }

    private ResultActions rules(long policyId, String rules) throws Exception {
        return send(hr, put("/api/leave-policies/" + policyId + "/rules"), "{'rules':[" + rules + "]}");
    }

    private String rule(String code, String quota, String accrual, String cap, String from) {
        return json("{'leaveTypeId':%d,'annualQuota':%s,'accrual':'%s','carryForwardCap':%s,'effectiveFrom':'%s'}",
                typeId(code), quota, accrual, cap, from);
    }

    @Test
    void policiesListTheirCurrentRulesAndEmployees() throws Exception {
        mvc.perform(get("/api/leave-policies").with(as(hr)))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Standard policy"))
                .andExpect(jsonPath("$[0].isDefault").value(true))
                .andExpect(jsonPath("$[0].employeeCount").value(5))
                .andExpect(jsonPath("$[0].rules", hasSize(5)))
                .andExpect(jsonPath("$[0].rules[0].leaveTypeName").value("Casual leave"))
                .andExpect(jsonPath("$[0].rules[0].accrual").value("MONTHLY"))
                .andExpect(jsonPath("$[0].rules[2].carryForwardCap").value(30.0));
        mvc.perform(get("/api/leave-policies").with(as(manager))).andExpect(status().isForbidden());
    }

    @Test
    @Tag("REQ-AUD-01")
    void newRuleVersionsApplyToAccrualsFromTheirEffectiveDate() throws Exception {
        mvc.perform(get("/api/leave-balances/me").with(as(employee))).andExpect(status().isOk());
        rules(defaultPolicy(), rule("CL", "24", "MONTHLY", "0", "2026-07-01") + ","
                + rule("SL", "12", "ANNUAL", "0", "2027-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rules", hasSize(7)));
        mvc.perform(get("/api/leave-policies").with(as(hr))).andExpect(jsonPath("$[0].rules", hasSize(7)));
        setToday(LocalDate.of(2026, 7, 2));
        accrualJob.run();
        assertThat(balance(employee, "CL", 2026, "allocated")).isEqualByComparingTo("8");
        assertThat(balance(employee, "SL", 2026, "allocated")).isEqualByComparingTo("10");
        mvc.perform(get("/api/leave-policies").with(as(hr))).andExpect(jsonPath("$[0].rules", hasSize(6)));
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'LEAVE_POLICY_RULES_ADDED'")
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void ruleChangesAreValidated() throws Exception {
        long policy = defaultPolicy();
        rules(policy, rule("CL", "24", "MONTHLY", "0", "2019-01-01")).andExpect(status().isUnprocessableContent());
        rules(policy, rule("UL", "5", "NONE", "0", "2027-01-01")).andExpect(status().isUnprocessableContent());
        rules(policy, rule("CL", "1", "MONTHLY", "0", "2027-01-01") + "," + rule("CL", "2", "MONTHLY", "0",
                "2027-02-01")).andExpect(status().isUnprocessableContent());
        rules(policy, rule("CL", "366", "MONTHLY", "0", "2027-01-01")).andExpect(status().isBadRequest());
        rules(policy, rule("CL", "1.234", "MONTHLY", "0", "2027-01-01")).andExpect(status().isBadRequest());
        rules(policy, "").andExpect(status().isBadRequest());
        rules(policy, "{'leaveTypeId':999999,'annualQuota':1,'accrual':'ANNUAL','carryForwardCap':0,"
                + "'effectiveFrom':'2027-01-01'}").andExpect(status().isNotFound());
        rules(424242, rule("CL", "1", "MONTHLY", "0", "2027-01-01")).andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT count(*) FROM leave_policy_rule").query(Integer.class).single()).isEqualTo(5);
    }

    @Test
    void policiesAreCreatedRenamedAndMadeDefault() throws Exception {
        String created = send(hr, post("/api/leave-policies"), "{'name':'Interns','description':'Short stays',"
                + "'isDefault':false,'active':true,'rules':[" + rule("CL", "6", "ANNUAL", "0", "2026-01-01") + "]}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeCount").value(0))
                .andExpect(jsonPath("$.rules[0].annualQuota").value(6.0))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(created, "$.id")).longValue();
        send(hr, post("/api/leave-policies"), "{'name':'interns','isDefault':false,'active':true}")
                .andExpect(status().isConflict());
        send(hr, put("/api/leave-policies/" + id), "{'name':'Interns 2026','isDefault':true,'active':true,'version':0}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.isDefault").value(true));
        assertThat(jdbc.sql("SELECT count(*) FROM leave_policy WHERE is_default").query(Integer.class).single())
                .isEqualTo(1);
        long standard = jdbc.sql("SELECT id FROM leave_policy WHERE name = 'Standard policy'").query(Long.class)
                .single();
        send(hr, put("/api/leave-policies/" + standard), "{'name':'Interns 2026','isDefault':false,'active':true,"
                + "'version':1}").andExpect(status().isConflict());
        send(hr, put("/api/leave-policies/" + id), "{'name':'Interns 2026','isDefault':false,'active':true,"
                + "'version':1}").andExpect(status().isUnprocessableContent());
        send(hr, put("/api/leave-policies/" + id), "{'name':'Interns 2026','isDefault':true,'active':false,"
                + "'version':1}").andExpect(status().isUnprocessableContent());
        send(hr, put("/api/leave-policies/" + id), "{'name':'Interns 2026','isDefault':true,'active':true,"
                + "'version':0}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        send(hr, post("/api/leave-policies"), "{'name':'Broken','isDefault':true,'active':false}")
                .andExpect(status().isUnprocessableContent());
        send(hr, put("/api/leave-policies/" + id), "{'name':'Interns 2026','isDefault':true,'active':true,"
                + "'description':'Updated','version':1}").andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Updated"));
        send(manager, post("/api/leave-policies"), "{'name':'Mine','isDefault':false,'active':true}")
                .andExpect(status().isForbidden());
    }

    @Test
    void editingKeepsNamesVersionsAndRulesForNewTypes() throws Exception {
        long standard = defaultPolicy();
        send(hr, put("/api/leave-policies/" + standard), "{'name':'STANDARD POLICY','isDefault':true,'active':true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        send(hr, put("/api/leave-policies/" + standard), "{'name':'STANDARD POLICY','isDefault':true,'active':true,"
                + "'version':0}").andExpect(status().isOk()).andExpect(jsonPath("$.name").value("STANDARD POLICY"));
        send(hr, put("/api/leave-policies/424242"), "{'name':'Ghost','isDefault':false,'active':true,'version':0}")
                .andExpect(status().isNotFound());
        send(hr, post("/api/leave-policies"), "{'name':'Contractors','isDefault':false,'active':false,'rules':[]}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.rules").isEmpty())
                .andExpect(jsonPath("$.active").value(false));
        jdbc.sql("""
                INSERT INTO leave_type (code, name, color, sort_order) VALUES ('STUDY', 'Study leave', '#000000', 9)""")
                .update();
        rules(standard, rule("STUDY", "4", "ANNUAL", "2", "2026-01-01")).andExpect(status().isOk());
        mvc.perform(get("/api/leave-policies").with(as(hr)))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Contractors"))
                .andExpect(jsonPath("$[0].employeeCount").value(0))
                .andExpect(jsonPath("$[1].rules", hasSize(6)));
    }
}
