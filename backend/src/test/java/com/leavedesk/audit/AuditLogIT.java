package com.leavedesk.audit;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-AUD-02")
class AuditLogIT extends SignedInIntegrationTest {

    private Person admin;
    private Person hr;
    private Person manager;

    @BeforeEach
    void setUp() {
        var department = data.department("ENG", "Engineering");
        admin = data.employee(department, null, Role.ADMIN);
        hr = data.employee(department, null, Role.HR);
        manager = data.employee(department, null, Role.MANAGER);
        entry(admin, "USER", "ROLES_CHANGED", "USER", "7", "Changed roles of a@example.com",
                "{\"roles\": [\"EMPLOYEE\"]}", "{\"roles\": [\"EMPLOYEE\", \"HR\"]}", "2026-03-01T10:00:00Z");
        entry(hr, "LEAVE", "LEAVE_APPROVED", "LEAVE_REQUEST", "42", "Approved 100% of request",
                null, "{\"status\": \"APPROVED\"}", "2026-03-02T10:00:00Z");
        entry(hr, "EMPLOYEE", "EMPLOYEE_UPDATED", "EMPLOYEE", "3", "Updated employee Asha",
                "{\"designation\": \"Engineer\"}", "{\"designation\": \"Lead\"}", "2026-03-03T19:00:00Z");
        entry(null, "SETTINGS", "SETTINGS_UPDATED", "ORG_SETTING", "1", "Updated organisation settings",
                null, null, "2026-03-04T10:00:00Z");
    }

    private void entry(Person actor, String category, String action, String entityType, String entityId,
            String summary, String before, String after, String at) {
        Map<String, Object> params = new HashMap<>();
        params.put("actor", actor == null ? null : actor.userId());
        params.put("label", actor == null ? "system" : actor.email());
        params.put("action", action);
        params.put("category", category);
        params.put("type", entityType);
        params.put("id", entityId);
        params.put("summary", summary);
        params.put("before", before);
        params.put("after", after);
        params.put("at", at);
        jdbc.sql("""
                        INSERT INTO audit_log (actor_id, actor_label, action, category, entity_type, entity_id,
                                               summary, before_data, after_data, ip_address, created_at)
                        VALUES (:actor, :label, :action, :category, :type, :id, :summary, CAST(:before AS jsonb),
                                CAST(:after AS jsonb), '10.0.0.1', CAST(:at AS timestamptz))""")
                .params(params)
                .update();
    }

    @Test
    void administratorsSeeEverythingNewestFirstWithStructuredValues() throws Exception {
        mvc.perform(get("/api/audit-logs").with(signedIn(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].action", contains("SETTINGS_UPDATED", "EMPLOYEE_UPDATED",
                        "LEAVE_APPROVED", "ROLES_CHANGED")))
                .andExpect(jsonPath("$.items[0].actor.id").isEmpty())
                .andExpect(jsonPath("$.items[0].actor.label").value("system"))
                .andExpect(jsonPath("$.items[3].actor.id").value(admin.userId()))
                .andExpect(jsonPath("$.items[3].category").value("USER"))
                .andExpect(jsonPath("$.items[3].entityType").value("USER"))
                .andExpect(jsonPath("$.items[3].entityId").value("7"))
                .andExpect(jsonPath("$.items[3].before.roles", contains("EMPLOYEE")))
                .andExpect(jsonPath("$.items[3].after.roles", contains("EMPLOYEE", "HR")))
                .andExpect(jsonPath("$.items[3].ipAddress").value("10.0.0.1"))
                .andExpect(jsonPath("$.items[3].createdAt").value("2026-03-01T10:00:00Z"))
                .andExpect(jsonPath("$.items[2].before").isEmpty());
    }

    @Test
    void hrSeesOnlyLeaveAttendanceBalancePolicyAndEmployeeHistory() throws Exception {
        mvc.perform(get("/api/audit-logs").with(signedIn(hr)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].category", containsInAnyOrder("LEAVE", "EMPLOYEE")))
                .andExpect(jsonPath("$.totalItems").value(2));
        mvc.perform(get("/api/audit-logs").param("category", "LEAVE").with(signedIn(hr)))
                .andExpect(jsonPath("$.items[*].action", contains("LEAVE_APPROVED")));
        for (String hidden : new String[] {"USER", "SETTINGS", "AUTH", "ORGANIZATION"}) {
            mvc.perform(get("/api/audit-logs").param("category", hidden).with(signedIn(hr)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    @Tag("REQ-RBAC-05")
    void othersCannotReadTheAuditLog() throws Exception {
        mvc.perform(get("/api/audit-logs").with(signedIn(manager))).andExpect(status().isForbidden());
        mvc.perform(get("/api/audit-logs")).andExpect(status().isUnauthorized());
    }

    @Test
    void filtersCombine() throws Exception {
        mvc.perform(get("/api/audit-logs").param("actorId", String.valueOf(hr.userId())).with(signedIn(admin)))
                .andExpect(jsonPath("$.totalItems").value(2));
        mvc.perform(get("/api/audit-logs").param("entityType", "EMPLOYEE").param("entityId", "3")
                        .with(signedIn(admin)))
                .andExpect(jsonPath("$.items[*].action", contains("EMPLOYEE_UPDATED")));
        mvc.perform(get("/api/audit-logs").param("q", "100%").with(signedIn(admin)))
                .andExpect(jsonPath("$.items[*].action", contains("LEAVE_APPROVED")));
        mvc.perform(get("/api/audit-logs").param("q", admin.email().toUpperCase()).with(signedIn(admin)))
                .andExpect(jsonPath("$.items[*].action", contains("ROLES_CHANGED")));
        mvc.perform(get("/api/audit-logs").param("q", "_").with(signedIn(admin)))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void dateFiltersAreInclusiveOrganisationDays() throws Exception {
        // 2026-03-03T19:00Z is already 4 March in Asia/Kolkata.
        mvc.perform(get("/api/audit-logs").param("from", "2026-03-02").param("to", "2026-03-03")
                        .with(signedIn(admin)))
                .andExpect(jsonPath("$.items[*].action", contains("LEAVE_APPROVED")));
        mvc.perform(get("/api/audit-logs").param("from", "2026-03-04").with(signedIn(admin)))
                .andExpect(jsonPath("$.items[*].action", contains("SETTINGS_UPDATED", "EMPLOYEE_UPDATED")));
        mvc.perform(get("/api/audit-logs").param("from", "2026-03-05").param("to", "2026-03-01")
                        .with(signedIn(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The start date must not be after the end date."));
    }

    @Test
    @Tag("REQ-AUD-01")
    void entriesWrittenByTheApplicationCarryActorAddressAndValues() throws Exception {
        jdbc.sql("DELETE FROM audit_log").update();
        mvc.perform(patch("/api/departments/{id}/status", data.department("SAL", "Sales").getId())
                        .with(signedIn(admin)).with(csrf()).with(request -> {
                            request.setRemoteAddr("203.0.113.9");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/audit-logs").param("size", "1").with(signedIn(admin)))
                .andExpect(jsonPath("$.items[0].action").value("DEPARTMENT_DEACTIVATED"))
                .andExpect(jsonPath("$.items[0].actor.id").value(admin.userId()))
                .andExpect(jsonPath("$.items[0].actor.label").value(admin.email()))
                .andExpect(jsonPath("$.items[0].ipAddress").value("203.0.113.9"))
                .andExpect(jsonPath("$.items[0].before.active").value(true))
                .andExpect(jsonPath("$.items[0].after.active").value(false))
                .andExpect(jsonPath("$.size").value(1));
    }
}
