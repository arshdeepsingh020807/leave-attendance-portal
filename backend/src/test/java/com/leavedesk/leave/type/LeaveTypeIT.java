package com.leavedesk.leave.type;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;

@Tag("REQ-LV-01")
class LeaveTypeIT extends LeaveIntegrationTest {

    private static final String BODY = "{'code':%s,'name':'%s','description':'Time to study','paid':true,"
            + "'requiresBalance':true,'allowHalfDay':false,'maxBackdateDays':2,'maxConsecutiveDays':5,"
            + "'compOff':%s,'color':'#123abc','active':%s,'sortOrder':6,'version':%s}";

    private ResultActions create(Person actor, String code, String name, boolean compOff) throws Exception {
        return mvc.perform(post("/api/leave-types").with(as(actor)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json(BODY, code == null ? "null" : "'" + code + "'", name, compOff, true, "null")));
    }

    private ResultActions update(long id, String code, String name, boolean compOff, boolean active, int version)
            throws Exception {
        return mvc.perform(put("/api/leave-types/" + id).with(as(hr)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(BODY, code == null ? "null" : "'" + code + "'", name, compOff, active, version)));
    }

    @Test
    void everyoneSeesActiveTypesAndPolicyManagersSeeAll() throws Exception {
        jdbc.sql("UPDATE leave_type SET active = FALSE WHERE code = 'UL'").update();
        mvc.perform(get("/api/leave-types").with(as(employee)))
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].code").value("CL"))
                .andExpect(jsonPath("$[0].maxConsecutiveDays").value(3))
                .andExpect(jsonPath("$[0].requiresBalance").value(true))
                .andExpect(jsonPath("$[3].compOff").value(true));
        mvc.perform(get("/api/leave-types?includeInactive=true").with(as(hr))).andExpect(jsonPath("$", hasSize(5)));
        mvc.perform(get("/api/leave-types?includeInactive=true").with(as(employee)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-types")).andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("REQ-AUD-01")
    void policyManagersCreateAndEditTypes() throws Exception {
        String body = create(hr, "STUDY", "Study leave", false).andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("STUDY"))
                .andExpect(jsonPath("$.allowHalfDay").value(false))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) com.jayway.jsonpath.JsonPath.read(body, "$.id")).longValue();
        update(id, null, "Study and exam leave", false, false, 0).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Study and exam leave"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.version").value(1));
        update(id, "STUDY", "Study and exam leave", false, true, 1).andExpect(status().isOk());
        assertThat(auditRows("LEAVE_TYPE_CREATED", id)).isEqualTo(1);
        assertThat(auditRows("LEAVE_TYPE_UPDATED", id)).isEqualTo(2);
    }

    @Test
    void typeRulesAndValidation() throws Exception {
        create(hr, "CL", "Another casual", false).andExpect(status().isConflict());
        create(hr, "NEWTYPE", "casual LEAVE", false).andExpect(status().isConflict());
        create(hr, "COMP2", "Second comp-off", true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only one leave type can hold comp-off credits."));
        create(hr, null, "No code", false).andExpect(status().isBadRequest());
        create(hr, "bad code", "Bad", false).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").exists());
        long casual = typeId("CL");
        update(casual, "CX", "Casual leave", false, true, 0).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("The code of a leave type cannot be changed."));
        update(casual, null, "Casual leave", false, true, 5).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
        update(casual, null, "Sick leave", false, true, 0).andExpect(status().isConflict());
        update(casual, null, "Casual leave", true, true, 0).andExpect(status().isConflict());
        update(typeId("CO"), null, "Compensatory leave", true, true, 0).andExpect(status().isOk());
        update(424242, null, "Ghost", false, true, 0).andExpect(status().isNotFound());
    }

    @Test
    @Tag("REQ-RBAC-05")
    void otherRolesCannotChangeTypes() throws Exception {
        create(employee, "STUDY", "Study leave", false).andExpect(status().isForbidden());
        create(manager, "STUDY", "Study leave", false).andExpect(status().isForbidden());
        mvc.perform(put("/api/leave-types/" + typeId("CL")).with(as(employee)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(BODY, "'CL'", "Casual leave", false, true, 0)))
                .andExpect(status().isForbidden());
    }
}
