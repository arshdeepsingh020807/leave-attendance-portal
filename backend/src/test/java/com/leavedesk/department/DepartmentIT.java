package com.leavedesk.department;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-EMP-06")
class DepartmentIT extends SignedInIntegrationTest {

    private Department engineering;
    private Person admin;
    private Person hr;
    private Person member;

    @BeforeEach
    void setUp() {
        engineering = data.department("ENG", "Engineering");
        admin = data.employee(engineering, null, Role.ADMIN);
        hr = data.employee(engineering, null, Role.HR);
        member = data.employee(engineering, null);
        data.deactivate(data.employee(engineering, null));
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = (SELECT max(id) FROM employee)").update();
    }

    private ResultActions create(Person caller, String body) throws Exception {
        return mvc.perform(post("/api/departments").with(signedIn(caller)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(long id, String body) throws Exception {
        return mvc.perform(put("/api/departments/{id}", id).with(signedIn(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions setActive(long id, boolean active) throws Exception {
        return mvc.perform(patch("/api/departments/{id}/status", id).with(signedIn(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"active\":" + active + "}"));
    }

    @Test
    void anySignedInUserSeesDepartmentsWithHeadAndActiveHeadcount() throws Exception {
        jdbc.sql("UPDATE department SET head_employee_id = ? WHERE id = ?")
                .params(hr.employeeId(), engineering.getId()).update();
        data.department("SAL", "Sales");
        mvc.perform(get("/api/departments").with(signedIn(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", contains("ENG", "SAL")))
                .andExpect(jsonPath("$[0].headcount").value(3))
                .andExpect(jsonPath("$[0].head.id").value(hr.employeeId()))
                .andExpect(jsonPath("$[0].head.name").value(hr.employee().getFullName()))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[1].headcount").value(0))
                .andExpect(jsonPath("$[1].head").isEmpty());
        mvc.perform(get("/api/departments")).andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("REQ-AUD-01")
    void administratorsCreateDepartments() throws Exception {
        create(admin, "{\"code\":\"fin\",\"name\":\" Finance \",\"description\":\"Money\",\"headEmployeeId\":"
                + member.employeeId() + "}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("FIN"))
                .andExpect(jsonPath("$.name").value("Finance"))
                .andExpect(jsonPath("$.head.id").value(member.employeeId()))
                .andExpect(jsonPath("$.headcount").value(0))
                .andExpect(jsonPath("$.version").value(0));
        assertThat(jdbc.sql("SELECT after_data->>'code' FROM audit_log WHERE action = 'DEPARTMENT_CREATED'")
                .query(String.class).single()).isEqualTo("FIN");
    }

    @Test
    void duplicateCodesAndNamesAreConflicts() throws Exception {
        create(admin, "{\"code\":\"ENG\",\"name\":\"Engineering Two\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This department code is already in use."));
        create(admin, "{\"code\":\"EN2\",\"name\":\"ENGINEERING\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A department with this name already exists."));
    }

    @Test
    void fieldsAreValidated() throws Exception {
        create(admin, "{\"code\":\"1X\",\"name\":\"\",\"description\":\"" + "d".repeat(301) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").value("Use 2 to 10 letters or digits, starting with a letter."))
                .andExpect(jsonPath("$.errors.name").value("Enter a department name."))
                .andExpect(jsonPath("$.errors.description").value("Use no more than 300 characters."));
        create(admin, "{\"code\":\"FIN\",\"name\":\"Finance\",\"headEmployeeId\":9999}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Choose an active employee as the department head."));
    }

    @Test
    @Tag("REQ-RBAC-05")
    void onlyDepartmentManagersMayChangeDepartments() throws Exception {
        create(hr, "{\"code\":\"FIN\",\"name\":\"Finance\"}").andExpect(status().isForbidden());
        create(member, "{\"code\":\"FIN\",\"name\":\"Finance\"}").andExpect(status().isForbidden());
        mvc.perform(put("/api/departments/{id}", engineering.getId()).with(signedIn(hr)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"ENG\",\"name\":\"X\",\"version\":0}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/departments/{id}/status", engineering.getId()).with(signedIn(hr)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @Tag("REQ-AUD-01")
    void updatesNeedTheCurrentVersion() throws Exception {
        update(engineering.getId(), "{\"code\":\"ENG\",\"name\":\"Product Engineering\",\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Product Engineering"))
                .andExpect(jsonPath("$.version").value(1));
        update(engineering.getId(), "{\"code\":\"ENG\",\"name\":\"Again\",\"version\":0}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
        update(engineering.getId(), "{\"code\":\"ENG\",\"name\":\"Again\"}").andExpect(status().isConflict());
        update(9999, "{\"code\":\"ENG\",\"name\":\"Again\",\"version\":0}").andExpect(status().isNotFound());
        assertThat(jdbc.sql("""
                        SELECT (before_data->>'name') || ' -> ' || (after_data->>'name') FROM audit_log
                        WHERE action = 'DEPARTMENT_UPDATED'""").query(String.class).single())
                .isEqualTo("Engineering -> Product Engineering");
    }

    @Test
    void aDepartmentWithActiveEmployeesCannotBeDeactivated() throws Exception {
        setActive(engineering.getId(), false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEPARTMENT_IN_USE"))
                .andExpect(jsonPath("$.detail")
                        .value("Move this department's active employees to another department first."));
    }

    @Test
    @Tag("REQ-AUD-01")
    void anEmptyDepartmentCanBeDeactivatedAndReactivated() throws Exception {
        Department sales = data.department("SAL", "Sales");
        setActive(sales.getId(), false).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        setActive(sales.getId(), false).andExpect(status().isOk());
        setActive(sales.getId(), true).andExpect(jsonPath("$.active").value(true));
        assertThat(jdbc.sql("SELECT string_agg(action, ',' ORDER BY id) FROM audit_log WHERE entity_type = 'DEPARTMENT'")
                .query(String.class).single()).isEqualTo("DEPARTMENT_DEACTIVATED,DEPARTMENT_ACTIVATED");
    }
}
