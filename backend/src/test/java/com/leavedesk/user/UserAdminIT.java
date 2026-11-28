package com.leavedesk.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.leavedesk.auth.Sessions;
import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.department.Department;
import com.leavedesk.employee.EmployeeEvents;
import com.leavedesk.support.TestData;
import com.leavedesk.support.TestData.Person;

import jakarta.servlet.http.Cookie;

@RecordApplicationEvents
class UserAdminIT extends SignedInIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-06-15T06:00:00Z");

    @Autowired
    private ApplicationEvents events;

    private Department engineering;
    private Person admin;
    private Person hr;
    private Person manager;
    private Person employee;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        engineering = data.department("ENG", "Engineering");
        admin = data.employee(engineering, null, Role.ADMIN);
        hr = data.employee(engineering, null, Role.HR);
        manager = data.employee(engineering, null, Role.MANAGER);
        employee = data.employee(engineering, manager);
    }

    private static MockHttpServletRequestBuilder roles(long userId, String body) {
        return put("/api/users/{id}/roles", userId).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder setStatus(long userId, boolean active) {
        return patch("/api/users/{id}/status", userId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":" + active + "}");
    }

    private String auditOf(String action) {
        return jdbc.sql("SELECT coalesce(before_data::text, 'null') || ' -> ' || after_data::text FROM audit_log WHERE action = ?")
                .param(action).query(String.class).single();
    }

    @Test
    @Tag("REQ-RBAC-05")
    void listsAccountsWithTheirEmployeeRecordAndRoles() throws Exception {
        mvc.perform(get("/api/users").param("q", manager.employee().getEmployeeCode().toLowerCase()).with(signedIn(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].userId").value(manager.userId()))
                .andExpect(jsonPath("$.items[0].employeeId").value(manager.employeeId()))
                .andExpect(jsonPath("$.items[0].email").value(manager.email()))
                .andExpect(jsonPath("$.items[0].name").value(manager.employee().getFullName()))
                .andExpect(jsonPath("$.items[0].employeeCode").value(manager.employee().getEmployeeCode()))
                .andExpect(jsonPath("$.items[0].department").value("Engineering"))
                .andExpect(jsonPath("$.items[0].roles", contains("EMPLOYEE", "MANAGER")))
                .andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].lastLoginAt").doesNotExist());
    }

    @Test
    @Tag("REQ-RBAC-05")
    void filtersByRoleActiveStateAndText() throws Exception {
        data.deactivate(employee);
        mvc.perform(get("/api/users").param("role", "HR").with(signedIn(admin)))
                .andExpect(jsonPath("$.items[*].userId", contains((int) hr.userId())));
        mvc.perform(get("/api/users").param("active", "false").with(signedIn(admin)))
                .andExpect(jsonPath("$.items[*].userId", contains((int) employee.userId())));
        mvc.perform(get("/api/users").param("q", "%").with(signedIn(admin)))
                .andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/users").param("q", admin.email().toUpperCase()).with(signedIn(admin)))
                .andExpect(jsonPath("$.items[*].userId", contains((int) admin.userId())));
    }

    @Test
    void sortsAndPagesWithAWhitelist() throws Exception {
        mvc.perform(get("/api/users").param("sort", "email,desc").param("size", "2").param("page", "1")
                        .with(signedIn(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[*].email", contains(hr.email(), admin.email())));
        mvc.perform(get("/api/users").param("sort", "password_hash").with(signedIn(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Sorting by 'password_hash' is not supported."));
    }

    static Stream<Arguments> adminEndpoints() {
        return Stream.of(
                Arguments.of("list", (Supplier<MockHttpServletRequestBuilder>) () -> get("/api/users")),
                Arguments.of("roles", (Supplier<MockHttpServletRequestBuilder>) () -> roles(1, "{\"roles\":[]}")),
                Arguments.of("status", (Supplier<MockHttpServletRequestBuilder>) () -> setStatus(1, false)),
                Arguments.of("reset link",
                        (Supplier<MockHttpServletRequestBuilder>) () -> post("/api/users/{id}/reset-link", 1)),
                Arguments.of("roles matrix", (Supplier<MockHttpServletRequestBuilder>) () -> get("/api/roles")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("adminEndpoints")
    @Tag("REQ-RBAC-05")
    @Tag("REQ-RBAC-06")
    void otherRolesAreForbidden(String name, Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        for (Person caller : List.of(hr, manager, employee)) {
            mvc.perform(request.get().with(signedIn(caller)).with(csrf()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        mvc.perform(request.get().with(csrf())).andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("REQ-RBAC-06")
    @Tag("REQ-AUD-01")
    void assigningRolesKeepsEmployeeEndsSessionsAndIsAudited() throws Exception {
        Cookie session = Sessions.signIn(mvc, employee.email(), TestData.PASSWORD);

        mvc.perform(roles(employee.userId(), "{\"roles\":[\"HR\"]}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("EMPLOYEE", "HR")));

        assertThat(Sessions.meStatus(mvc, session)).isEqualTo(401);
        assertThat(data.principal(employee).has(Permission.LEAVE_APPROVE_HR)).isTrue();
        assertThat(auditOf("ROLES_CHANGED")).isEqualTo("{\"roles\": [\"EMPLOYEE\"]} -> {\"roles\": [\"EMPLOYEE\", \"HR\"]}");
    }

    @Test
    @Tag("REQ-RBAC-06")
    void unchangedRolesChangeNothing() throws Exception {
        Cookie session = Sessions.signIn(mvc, manager.email(), TestData.PASSWORD);
        mvc.perform(roles(manager.userId(), "{\"roles\":[\"MANAGER\",\"EMPLOYEE\"]}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isOk());
        assertThat(Sessions.meStatus(mvc, session)).isEqualTo(200);
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'ROLES_CHANGED'").query(Integer.class)
                .single()).isZero();
    }

    @Test
    @Tag("REQ-RBAC-06")
    void theLastActiveAdministratorCannotLoseTheRole() throws Exception {
        mvc.perform(roles(admin.userId(), "{\"roles\":[\"HR\"]}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ADMIN"));

        Person second = data.employee(engineering, null, Role.ADMIN);
        data.deactivate(second);
        mvc.perform(roles(admin.userId(), "{\"roles\":[\"HR\"]}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isConflict());

        Person third = data.employee(engineering, null, Role.ADMIN);
        mvc.perform(roles(admin.userId(), "{\"roles\":[\"HR\"]}").with(signedIn(third)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("EMPLOYEE", "HR")));
    }

    @Test
    @Tag("REQ-RBAC-06")
    void aManagerWithActiveReportsKeepsTheManagerRole() throws Exception {
        mvc.perform(roles(manager.userId(), "{\"roles\":[]}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HAS_DIRECT_REPORTS"))
                .andExpect(jsonPath("$.directReports", contains(employee.employee().getFullName())));
        data.deactivate(employee);
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(employee.employeeId()).update();
        mvc.perform(roles(manager.userId(), "{\"roles\":[]}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("EMPLOYEE")));
    }

    @Test
    void invalidRoleRequestsAreRejected() throws Exception {
        mvc.perform(roles(employee.userId(), "{}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.roles").value("Choose the roles to assign."));
        mvc.perform(roles(employee.userId(), "{\"roles\":[\"OWNER\"]}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        mvc.perform(roles(9999, "{\"roles\":[]}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @Tag("REQ-AUTH-10")
    @Tag("REQ-EMP-05")
    @Tag("REQ-AUD-01")
    void deactivationBlocksSignInEndsSessionsAndPublishesTheEvent() throws Exception {
        Cookie session = Sessions.signIn(mvc, employee.email(), TestData.PASSWORD);

        mvc.perform(setStatus(employee.userId(), false).with(signedIn(admin)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        assertThat(Sessions.meStatus(mvc, session)).isEqualTo(401);
        assertThat(Sessions.canSignIn(mvc, employee.email(), TestData.PASSWORD)).isFalse();
        assertThat(jdbc.sql("SELECT status || ' ' || exit_date FROM employee WHERE id = ?")
                .param(employee.employeeId()).query(String.class).single()).isEqualTo("INACTIVE 2026-06-15");
        assertThat(events.stream(EmployeeEvents.Deactivated.class))
                .containsExactly(new EmployeeEvents.Deactivated(employee.employeeId(), employee.userId()));
        assertThat(auditOf("USER_DEACTIVATED")).isEqualTo(
                "{\"active\": true, \"status\": \"ACTIVE\", \"exitDate\": null} -> "
                        + "{\"active\": false, \"status\": \"INACTIVE\", \"exitDate\": \"2026-06-15\"}");
        // History is kept: the records still exist.
        assertThat(jdbc.sql("SELECT count(*) FROM employee WHERE id = ?").param(employee.employeeId())
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    @Tag("REQ-EMP-05")
    void activationReversesTheStatusAndClearsTheExitDate() throws Exception {
        mvc.perform(setStatus(employee.userId(), false).with(signedIn(admin)).with(csrf())).andExpect(status().isOk());
        mvc.perform(setStatus(employee.userId(), true).with(signedIn(admin)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        assertThat(jdbc.sql("SELECT status || ' ' || coalesce(exit_date::text, 'none') FROM employee WHERE id = ?")
                .param(employee.employeeId()).query(String.class).single()).isEqualTo("ACTIVE none");
        assertThat(Sessions.canSignIn(mvc, employee.email(), TestData.PASSWORD)).isTrue();
        assertThat(events.stream(EmployeeEvents.Deactivated.class)).hasSize(1);
    }

    @Test
    @Tag("REQ-EMP-05")
    void repeatingTheCurrentStatusIsANoOp() throws Exception {
        mvc.perform(setStatus(employee.userId(), true).with(signedIn(admin)).with(csrf())).andExpect(status().isOk());
        assertThat(events.stream(EmployeeEvents.Deactivated.class)).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log").query(Integer.class).single()).isZero();
    }

    @Test
    @Tag("REQ-EMP-05")
    void someoneWhoHasNotJoinedYetLeavesOnTheirJoiningDate() throws Exception {
        Person future = data.person(engineering, null, LocalDate.of(2026, 7, 1));
        mvc.perform(setStatus(future.userId(), false).with(signedIn(admin)).with(csrf())).andExpect(status().isOk());
        assertThat(jdbc.sql("SELECT exit_date FROM employee WHERE id = ?").param(future.employeeId())
                .query(LocalDate.class).single()).isEqualTo(LocalDate.of(2026, 7, 1));
    }

    @Test
    void administratorsCannotChangeTheirOwnStatus() throws Exception {
        mvc.perform(setStatus(admin.userId(), false).with(signedIn(admin)).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("You cannot change the status of your own account."));
    }

    @Test
    @Tag("REQ-RBAC-06")
    void theLastActiveAdministratorCannotBeDeactivated() throws Exception {
        AuthenticatedUser accountManager = new AuthenticatedUser(hr.userId(), hr.employeeId(), hr.email(), "HR",
                Set.of(Role.EMPLOYEE), Set.of(Permission.USER_MANAGE), true, null);
        mvc.perform(setStatus(admin.userId(), false).with(as(accountManager)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ADMIN"));
        assertThat(events.stream(EmployeeEvents.Deactivated.class)).isEmpty();
    }

    @Test
    @Tag("REQ-EMP-05")
    void someoneWithActiveDirectReportsCannotBeDeactivated() throws Exception {
        Person second = data.employee(engineering, manager);
        mvc.perform(setStatus(manager.userId(), false).with(signedIn(admin)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HAS_DIRECT_REPORTS"))
                .andExpect(jsonPath("$.detail").value("Reassign this employee's direct reports first."))
                .andExpect(jsonPath("$.directReports", contains(employee.employee().getFullName(),
                        second.employee().getFullName())));
        assertThat(jdbc.sql("SELECT active FROM app_user WHERE id = ?").param(manager.userId())
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    @Tag("REQ-AUTH-05")
    @Tag("REQ-AUD-01")
    void administratorsIssueAResetLinkThatWorksOnceAndIsNotAudited() throws Exception {
        String response = mvc.perform(post("/api/users/{id}/reset-link", employee.userId()).with(signedIn(admin))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").value("2026-06-15T06:30:00Z"))
                .andReturn().getResponse().getContentAsString();
        String token = response.replaceAll(".*token=([A-Za-z0-9_-]+).*", "$1");
        assertThat(response).contains("http://localhost:5173/reset-password?token=" + token);
        assertThat(jdbc.sql("SELECT issued_by FROM password_reset_token").query(Long.class).single())
                .isEqualTo(admin.userId());
        assertThat(auditOf("RESET_LINK_ISSUED")).doesNotContain(token).contains("2026-06-15T06:30:00Z");

        String body = "{\"token\":\"" + token + "\",\"newPassword\":\"Issued-Link-Pass-9\"}";
        mvc.perform(post("/api/auth/reset-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/reset-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isGone());
        assertThat(Sessions.canSignIn(mvc, employee.email(), "Issued-Link-Pass-9")).isTrue();
    }

    @Test
    @Tag("REQ-AUTH-05")
    void resetLinksNeedAnActiveExistingAccount() throws Exception {
        data.deactivate(employee);
        mvc.perform(post("/api/users/{id}/reset-link", employee.userId()).with(signedIn(admin)).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Activate this account before issuing a password reset link."));
        mvc.perform(post("/api/users/{id}/reset-link", 9999).with(signedIn(admin)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void statusRequestsAreValidated() throws Exception {
        mvc.perform(patch("/api/users/{id}/status", employee.userId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{}").with(signedIn(admin)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.active").value("Choose whether the account is active."));
        mvc.perform(setStatus(9999, false).with(signedIn(admin)).with(csrf())).andExpect(status().isNotFound());
    }
}
