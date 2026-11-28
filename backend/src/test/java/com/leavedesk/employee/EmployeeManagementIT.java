package com.leavedesk.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.auth.MailingIntegrationTest;
import com.leavedesk.auth.Sessions;
import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Tag("REQ-EMP-01")
@RecordApplicationEvents
class EmployeeManagementIT extends MailingIntegrationTest {

    @Autowired
    private ApplicationEvents events;

    @Autowired
    private JsonMapper json;

    private Department engineering;
    private Person admin;
    private Person hr;
    private Person manager;
    private Person employee;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-02-02T04:30:00Z"));
        engineering = data.department("ENG", "Engineering");
        admin = data.employee(engineering, null, Role.ADMIN);
        hr = data.employee(engineering, null, Role.HR);
        manager = data.employee(engineering, null, Role.MANAGER);
        employee = data.employee(engineering, manager);
    }

    private String newEmployee(String extra) {
        return """
                {"email":"Neha.Shah@Example.com","employeeCode":"eng-042","firstName":" Neha ","lastName":"Shah",
                 "designation":"Analyst","departmentId":%d,"joiningDate":"2026-02-01","employmentType":"CONTRACT"%s}"""
                .formatted(engineering.getId(), extra);
    }

    private ResultActions create(Person caller, String body) throws Exception {
        return mvc.perform(post("/api/employees").with(signedIn(caller)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(Person caller, Person target, String changes) throws Exception {
        int version = jdbc.sql("SELECT version FROM employee WHERE id = ?").param(target.employeeId())
                .query(Integer.class).single();
        return update(caller, target, changes, version);
    }

    private ResultActions update(Person caller, Person target, String changes, int version) throws Exception {
        long policy = jdbc.sql("SELECT id FROM leave_policy").query(Long.class).single();
        long schedule = jdbc.sql("SELECT id FROM work_schedule").query(Long.class).single();
        String body = """
                {"email":"%s","employeeCode":"%s","firstName":"Person","lastName":"Renamed","designation":"Lead",
                 "departmentId":%d,"managerId":%s,"joiningDate":"2024-01-01","employmentType":"FULL_TIME",
                 "leavePolicyId":%d,"workScheduleId":%d,"version":%d}"""
                .formatted(target.email(), target.employee().getEmployeeCode(), engineering.getId(),
                        target.employee().getManager() == null ? "null" : target.employee().getManager().getId(),
                        policy, schedule, version);
        ObjectNode merged = (ObjectNode) json.readTree(body);
        merged.setAll((ObjectNode) json.readTree("{" + changes + "}"));
        return mvc.perform(put("/api/employees/{id}", target.employeeId()).with(signedIn(caller)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(merged.toString()));
    }

    @Test
    @Tag("REQ-AUTH-05")
    void creatingAnEmployeeAlsoCreatesTheAccountAndASetupLink() throws Exception {
        when(mailer.enabled()).thenReturn(true);
        String response = create(hr, newEmployee(",\"managerId\":" + manager.employeeId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employee.email").value("neha.shah@example.com"))
                .andExpect(jsonPath("$.employee.employeeCode").value("ENG-042"))
                .andExpect(jsonPath("$.employee.name").value("Neha Shah"))
                .andExpect(jsonPath("$.employee.employmentType").value("CONTRACT"))
                .andExpect(jsonPath("$.employee.manager.id").value(manager.employeeId()))
                .andExpect(jsonPath("$.employee.details.leavePolicy.name").value("Standard policy"))
                .andExpect(jsonPath("$.employee.details.workSchedule.name").value("General shift"))
                .andExpect(jsonPath("$.employee.details.roles", contains("EMPLOYEE")))
                .andExpect(jsonPath("$.setupUrl", startsWith("http://localhost:5173/reset-password?token=")))
                .andExpect(jsonPath("$.setupExpiresAt").value("2026-02-05T04:30:00Z"))
                .andReturn().getResponse().getContentAsString();
        String url = json.readTree(response).get("setupUrl").asString();
        String token = url.substring(url.indexOf("token=") + 6);
        verify(mailer).sendAccountSetup(eq("neha.shah@example.com"), eq("Neha"), eq(url), any());

        // Nobody knows the initial password; the new employee chooses one through the link.
        mvc.perform(post("/api/auth/reset-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"newPassword\":\"Neha-Chooses-2026\"}"))
                .andExpect(status().isNoContent());
        assertThat(Sessions.canSignIn(mvc, "neha.shah@example.com", "Neha-Chooses-2026")).isTrue();
        assertThat(jdbc.sql("SELECT issued_by FROM password_reset_token").query(Long.class).single())
                .isEqualTo(hr.userId());
    }

    @Test
    @Tag("REQ-AUD-01")
    void creationIsAuditedWithoutTheSetupToken() throws Exception {
        String url = json.readTree(create(hr, newEmployee("")).andReturn().getResponse().getContentAsString())
                .get("setupUrl").asString();
        String audit = jdbc.sql("SELECT after_data::text FROM audit_log WHERE action = 'EMPLOYEE_CREATED'")
                .query(String.class).single();
        assertThat(audit).contains("\"employeeCode\": \"ENG-042\"", "\"roles\": [\"EMPLOYEE\"]")
                .doesNotContain(url.substring(url.indexOf("token=") + 6));
        verify(mailer, never()).sendAccountSetup(anyString(), anyString(), anyString(), any());
    }

    @Test
    @Tag("REQ-RBAC-06")
    void onlyRoleAssignersMayGiveANewEmployeeExtraRoles() throws Exception {
        create(hr, newEmployee(",\"roles\":[\"HR\"]")).andExpect(status().isForbidden());
        create(hr, newEmployee(",\"roles\":[\"EMPLOYEE\"]")).andExpect(status().isCreated());
        create(admin, newEmployee(",\"roles\":[\"MANAGER\"]").replace("Neha.Shah", "Neha2").replace("eng-042", "E43"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employee.details.roles", contains("EMPLOYEE", "MANAGER")));
    }

    @Test
    @Tag("REQ-RBAC-05")
    void employeesAndManagersCannotCreateOrEditRecords() throws Exception {
        for (Person caller : new Person[] {employee, manager}) {
            create(caller, newEmployee("")).andExpect(status().isForbidden());
            update(caller, employee, "\"designation\":\"Boss\"").andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/employees").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(newEmployee(""))).andExpect(status().isUnauthorized());
    }

    @Test
    void duplicateEmailOrEmployeeIdIsAConflict() throws Exception {
        create(hr, newEmployee("")).andExpect(status().isCreated());
        create(hr, newEmployee("").replace("eng-042", "ENG-043"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"))
                .andExpect(jsonPath("$.detail").value("An account with this email already exists."));
        create(hr, newEmployee("").replace("Neha.Shah", "Other"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This employee ID is already in use."));
        assertThat(jdbc.sql("SELECT count(*) FROM app_user").query(Integer.class).single()).isEqualTo(5);
    }

    @Test
    void invalidFieldsAreReportedPerField() throws Exception {
        create(hr, "{\"email\":\"nope\",\"employeeCode\":\"a b\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").value("Enter a valid email."))
                .andExpect(jsonPath("$.errors.employeeCode").value("Use 3 to 20 letters, digits or hyphens."))
                .andExpect(jsonPath("$.errors.firstName").value("Enter a first name."))
                .andExpect(jsonPath("$.errors.lastName").value("Enter a last name."))
                .andExpect(jsonPath("$.errors.designation").value("Enter a designation."))
                .andExpect(jsonPath("$.errors.departmentId").value("Choose a department."))
                .andExpect(jsonPath("$.errors.joiningDate").value("Enter a joining date."))
                .andExpect(jsonPath("$.errors.employmentType").value("Choose an employment type."));
    }

    @Test
    void referencedRecordsMustExistAndBeActive() throws Exception {
        jdbc.sql("UPDATE department SET active = FALSE WHERE id = ?").param(engineering.getId()).update();
        create(hr, newEmployee("")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Choose an active department."));
        jdbc.sql("UPDATE department SET active = TRUE").update();
        create(hr, newEmployee(",\"leavePolicyId\":999")).andExpect(jsonPath("$.detail")
                .value("Choose an active leave policy."));
        create(hr, newEmployee(",\"workScheduleId\":999")).andExpect(jsonPath("$.detail")
                .value("Choose an existing work schedule."));
    }

    @Test
    @Tag("REQ-AUD-01")
    void hrEditsTheRecordAndTheChangeIsAuditedBeforeAndAfter() throws Exception {
        update(hr, employee, "\"email\":\"New.Address@Example.com\",\"employeeCode\":\"new-7\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName").value("Renamed"))
                .andExpect(jsonPath("$.designation").value("Lead"))
                .andExpect(jsonPath("$.email").value("new.address@example.com"))
                .andExpect(jsonPath("$.employeeCode").value("NEW-7"))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(jdbc.sql("""
                        SELECT (before_data->>'designation') || ' -> ' || (after_data->>'designation') || ', '
                               || (after_data->>'email') FROM audit_log WHERE action = 'EMPLOYEE_UPDATED'""")
                .query(String.class).single()).isEqualTo("Engineer -> Lead, new.address@example.com");
        assertThat(events.stream(EmployeeEvents.ManagerChanged.class)).isEmpty();
    }

    @Test
    void aStaleVersionIsRejected() throws Exception {
        update(hr, employee, "").andExpect(status().isOk());
        update(hr, employee, "\"designation\":\"Other\"", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
        update(hr, employee, "\"version\":null")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.version").value("The record version is missing. Reload and try again."));
    }

    @Test
    void editingToAnotherEmployeesEmailIsAConflict() throws Exception {
        update(hr, employee, "\"email\":\"" + manager.email() + "\"")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("An account with this email already exists."));
    }

    @Test
    @Tag("REQ-EMP-04")
    void changingTheManagerPublishesAnEvent() throws Exception {
        Person other = data.employee(engineering, null, Role.MANAGER);
        update(hr, employee, "\"managerId\":" + other.employeeId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.manager.id").value(other.employeeId()));
        update(hr, employee, "\"managerId\":null").andExpect(status().isOk())
                .andExpect(jsonPath("$.manager").isEmpty());
        assertThat(events.stream(EmployeeEvents.ManagerChanged.class)).containsExactly(
                new EmployeeEvents.ManagerChanged(employee.employeeId(), manager.employeeId(), other.employeeId()),
                new EmployeeEvents.ManagerChanged(employee.employeeId(), other.employeeId(), null));
    }

    @Test
    @Tag("REQ-EMP-04")
    void managerAssignmentRules() throws Exception {
        update(hr, manager, "\"managerId\":" + manager.employeeId())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("An employee cannot be their own manager."));
        update(hr, employee, "\"managerId\":" + hr.employeeId())
                .andExpect(jsonPath("$.detail").value(hr.employee().getFullName() + " does not have the Manager role."));
        update(hr, employee, "\"managerId\":9999")
                .andExpect(jsonPath("$.detail").value("The selected manager does not exist."));

        Person inactive = data.employee(engineering, null, Role.MANAGER);
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(inactive.employeeId()).update();
        update(hr, employee, "\"managerId\":" + inactive.employeeId())
                .andExpect(jsonPath("$.detail")
                        .value(inactive.employee().getFullName() + " is inactive and cannot be assigned as a manager."));
        create(hr, newEmployee(",\"managerId\":" + hr.employeeId())).andExpect(status().isUnprocessableContent());
    }

    @Test
    @Tag("REQ-EMP-04")
    void reportingLoopsAreRejected() throws Exception {
        Person lead = data.employee(engineering, manager, Role.MANAGER);
        Person member = data.employee(engineering, lead, Role.MANAGER);
        update(hr, manager, "\"managerId\":" + member.employeeId())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(member.employee().getFullName()
                        + " already reports to this employee, directly or indirectly, so cannot be their manager."));
        assertThat(jdbc.sql("SELECT manager_id IS NULL FROM employee WHERE id = ?").param(manager.employeeId())
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void theJoiningDateCannotMovePastTheExitDate() throws Exception {
        jdbc.sql("UPDATE employee SET exit_date = DATE '2025-01-01' WHERE id = ?").param(employee.employeeId())
                .update();
        update(hr, employee, "\"joiningDate\":\"2025-06-01\"")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("The joining date cannot be after the exit date."));
    }

    @Test
    void movingDepartmentPolicyAndScheduleIsValidated() throws Exception {
        Department sales = data.department("SAL", "Sales");
        update(hr, employee, "\"departmentId\":" + sales.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.department.name").value("Sales"));
        update(hr, employee, "\"departmentId\":9999").andExpect(jsonPath("$.detail")
                .value("Choose an active department."));
        update(hr, employee, "\"departmentId\":" + sales.getId() + ",\"leavePolicyId\":9999")
                .andExpect(jsonPath("$.detail").value("Choose an active leave policy."));
        update(hr, employee, "\"departmentId\":" + sales.getId() + ",\"workScheduleId\":9999")
                .andExpect(jsonPath("$.detail").value("Choose an existing work schedule."));
        mvc.perform(put("/api/employees/{id}", 9999).with(signedIn(hr)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(newEmployee(",\"leavePolicyId\":1,"
                                + "\"workScheduleId\":1,\"version\":0")))
                .andExpect(status().isNotFound());
    }
}
