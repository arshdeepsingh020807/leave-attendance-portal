package com.leavedesk.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

class EmployeeRecordIT extends SignedInIntegrationTest {

    private Department engineering;
    private Person hr;
    private Person manager;
    private Person report;
    private Person colleague;

    @BeforeEach
    void setUp() {
        engineering = data.department("ENG", "Engineering");
        hr = data.employee(engineering, null, Role.HR);
        manager = data.employee(engineering, null, Role.MANAGER);
        report = data.employee(engineering, manager);
        colleague = data.employee(engineering, null);
        jdbc.sql("UPDATE employee SET phone = '+91 98765 43210', address = '12 MG Road' WHERE id = ?")
                .param(report.employeeId()).update();
    }

    private ResultActions view(Person viewer, Person target) throws Exception {
        return mvc.perform(get("/api/employees/{id}", target.employeeId()).with(signedIn(viewer)));
    }

    private int version(Person person) {
        return jdbc.sql("SELECT version FROM employee WHERE id = ?").param(person.employeeId())
                .query(Integer.class).single();
    }

    @Test
    @Tag("REQ-RBAC-02")
    void employeesSeeTheirOwnDetails() throws Exception {
        view(report, report).andExpect(status().isOk())
                .andExpect(jsonPath("$.restricted").value(false))
                .andExpect(jsonPath("$.firstName").value("Person"))
                .andExpect(jsonPath("$.name").value(report.employee().getFullName()))
                .andExpect(jsonPath("$.manager.id").value(manager.employeeId()))
                .andExpect(jsonPath("$.employmentType").value("FULL_TIME"))
                .andExpect(jsonPath("$.details.phone").value("+91 98765 43210"))
                .andExpect(jsonPath("$.details.address").value("12 MG Road"))
                .andExpect(jsonPath("$.details.leavePolicy.name").value("Standard policy"))
                .andExpect(jsonPath("$.details.workSchedule.name").value("General shift"))
                .andExpect(jsonPath("$.details.roles", contains("EMPLOYEE")))
                .andExpect(jsonPath("$.details.exitDate").isEmpty())
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    @Tag("REQ-RBAC-02")
    void colleaguesSeeOnlyThePublicCard() throws Exception {
        view(colleague, report).andExpect(status().isOk())
                .andExpect(jsonPath("$.restricted").value(true))
                .andExpect(jsonPath("$.details").isEmpty())
                .andExpect(jsonPath("$.email").value(report.email()))
                .andExpect(jsonPath("$.department.name").value("Engineering"));
    }

    @Test
    @Tag("REQ-RBAC-03")
    void managersSeeDetailsOfDirectReportsOnly() throws Exception {
        view(manager, report).andExpect(jsonPath("$.restricted").value(false))
                .andExpect(jsonPath("$.details.phone").value("+91 98765 43210"));
        view(manager, colleague).andExpect(jsonPath("$.restricted").value(true));
        Person indirect = data.employee(engineering, report);
        view(manager, indirect).andExpect(jsonPath("$.restricted").value(true));
    }

    @Test
    @Tag("REQ-RBAC-02")
    void hrSeesEveryonesDetailsIncludingFormerEmployees() throws Exception {
        view(hr, report).andExpect(jsonPath("$.restricted").value(false));
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(colleague.employeeId()).update();
        view(hr, colleague).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVE"));
        view(report, colleague).andExpect(status().isNotFound());
    }

    @Test
    void unknownEmployeesAreNotFoundAndSignInIsRequired() throws Exception {
        mvc.perform(get("/api/employees/{id}", 9999).with(signedIn(hr))).andExpect(status().isNotFound());
        mvc.perform(get("/api/employees/{id}", report.employeeId())).andExpect(status().isUnauthorized());
    }

    @Test
    void lookupsOfferActiveOptionsForForms() throws Exception {
        Department closed = data.department("OLD", "Archive");
        jdbc.sql("UPDATE department SET active = FALSE WHERE id = ?").param(closed.getId()).update();
        Person formerManager = data.employee(engineering, null, Role.MANAGER);
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(formerManager.employeeId()).update();

        mvc.perform(get("/api/lookups").with(signedIn(colleague)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departments[*].code", contains("ENG")))
                .andExpect(jsonPath("$.departments[0].name").value("Engineering"))
                .andExpect(jsonPath("$.managers[*].id", contains((int) manager.employeeId())))
                .andExpect(jsonPath("$.leavePolicies[*].name", contains("Standard policy")))
                .andExpect(jsonPath("$.workSchedules[*].name", contains("General shift")));
    }

    @Test
    @Tag("REQ-EMP-03")
    void theProfileShowsTheSignedInEmployeesOwnRecord() throws Exception {
        mvc.perform(get("/api/me/profile").with(signedIn(report)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(report.employeeId()))
                .andExpect(jsonPath("$.email").value(report.email()))
                .andExpect(jsonPath("$.department").value("Engineering"))
                .andExpect(jsonPath("$.managerName").value(manager.employee().getFullName()))
                .andExpect(jsonPath("$.phone").value("+91 98765 43210"))
                .andExpect(jsonPath("$.version").value(0));
        mvc.perform(get("/api/me/profile")).andExpect(status().isUnauthorized());
    }

    private ResultActions updateProfile(Person person, String fields) throws Exception {
        return mvc.perform(put("/api/me/profile").with(signedIn(person)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{" + fields + "}"));
    }

    @Test
    @Tag("REQ-EMP-03")
    @Tag("REQ-AUD-01")
    void employeesEditOnlyTheirContactDetails() throws Exception {
        clock.set(Instant.parse("2026-04-01T06:00:00Z"));
        updateProfile(report, """
                "phone":"+44 20 7946 0958","dateOfBirth":"1990-05-17","address":" 4 Park Lane ",
                "emergencyContactName":"Meera","emergencyContactPhone":"","designation":"CEO",
                "employeeCode":"HACKED","managerId":null,"version":0""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+44 20 7946 0958"))
                .andExpect(jsonPath("$.dateOfBirth").value("1990-05-17"))
                .andExpect(jsonPath("$.address").value("4 Park Lane"))
                .andExpect(jsonPath("$.emergencyContactPhone").isEmpty())
                .andExpect(jsonPath("$.designation").value("Engineer"))
                .andExpect(jsonPath("$.version").value(1));

        assertThat(jdbc.sql("SELECT designation || ' ' || employee_code || ' ' || manager_id FROM employee WHERE id = ?")
                .param(report.employeeId()).query(String.class).single())
                .isEqualTo("Engineer " + report.employee().getEmployeeCode() + " " + manager.employeeId());
        assertThat(jdbc.sql("SELECT before_data->>'phone' || ' -> ' || (after_data->>'phone') FROM audit_log "
                        + "WHERE action = 'PROFILE_UPDATED' AND entity_id = ?")
                .param(String.valueOf(report.employeeId())).query(String.class).single())
                .isEqualTo("+91 98765 43210 -> +44 20 7946 0958");
        // Nobody else's record changed.
        assertThat(version(colleague)).isZero();
    }

    @Test
    @Tag("REQ-EMP-03")
    void profileFieldsAreValidated() throws Exception {
        clock.set(Instant.parse("2026-04-01T06:00:00Z"));
        updateProfile(report, "\"phone\":\"call me\",\"emergencyContactPhone\":\"12\",\"version\":0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phone").value("Enter a valid phone number, such as +91 98765 43210."))
                .andExpect(jsonPath("$.errors.emergencyContactPhone")
                        .value("Enter a valid phone number, such as +91 98765 43210."));
        updateProfile(report, "\"dateOfBirth\":\"2026-04-01\",\"version\":0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.dateOfBirth").value("Enter a date of birth in the past."));
        updateProfile(report, "\"address\":\"" + "x".repeat(301) + "\",\"version\":0")
                .andExpect(jsonPath("$.errors.address").value("Use no more than 300 characters."));
        updateProfile(report, "\"phone\":\"+91 98765 43210\"")
                .andExpect(jsonPath("$.errors.version").value("The record version is missing. Reload and try again."));
    }

    @Test
    @Tag("REQ-EMP-03")
    void aStaleProfileVersionIsRejected() throws Exception {
        updateProfile(report, "\"phone\":\"+91 90000 00000\",\"version\":0").andExpect(status().isOk());
        updateProfile(report, "\"phone\":\"+91 91111 11111\",\"version\":0")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
    }
}
