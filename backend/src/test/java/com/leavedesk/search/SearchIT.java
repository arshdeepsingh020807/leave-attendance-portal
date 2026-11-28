package com.leavedesk.search;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-RBAC-07")
class SearchIT extends SignedInIntegrationTest {

    private Department engineering;
    private Person hr;
    private Person employee;
    private Person leaver;

    @BeforeEach
    void setUp() {
        engineering = data.department("ENG", "Engineering");
        hr = data.employee(engineering, null, Role.HR);
        employee = data.employee(engineering, null);
        leaver = data.employee(engineering, null);
        jdbc.sql("UPDATE employee SET first_name = 'Engel', last_name = 'Ex', status = 'INACTIVE' WHERE id = ?")
                .param(leaver.employeeId()).update();
        jdbc.sql("UPDATE employee SET first_name = 'Engin', last_name = 'Rao' WHERE id = ?")
                .param(employee.employeeId()).update();
    }

    @Test
    void findsPeopleAndDepartmentsTheViewerMaySee() throws Exception {
        mvc.perform(get("/api/search").param("q", " ENG ").with(signedIn(employee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employees[*].name", contains("Engin Rao")))
                .andExpect(jsonPath("$.employees[0].id").value(employee.employeeId()))
                .andExpect(jsonPath("$.employees[0].employeeCode").value(employee.employee().getEmployeeCode()))
                .andExpect(jsonPath("$.employees[0].designation").value("Engineer"))
                .andExpect(jsonPath("$.employees[0].department").value("Engineering"))
                .andExpect(jsonPath("$.departments[*].code", contains("ENG")))
                .andExpect(jsonPath("$.departments[0].name").value("Engineering"));
    }

    @Test
    void peopleWhoMayViewEveryoneAlsoFindFormerEmployees() throws Exception {
        mvc.perform(get("/api/search").param("q", "eng").with(signedIn(hr)))
                .andExpect(jsonPath("$.employees[*].name", contains("Engin Rao", "Engel Ex")));
    }

    @Test
    void employeeCodesMatchToo() throws Exception {
        mvc.perform(get("/api/search").param("q", hr.employee().getEmployeeCode().toLowerCase())
                        .with(signedIn(employee)))
                .andExpect(jsonPath("$.employees[*].id", contains((int) hr.employeeId())));
    }

    @Test
    void resultsAreCapped() throws Exception {
        for (int i = 0; i < 10; i++) {
            data.employee(engineering, null);
        }
        for (int i = 0; i < 6; i++) {
            data.department("D" + i + "X", "Person Team " + i);
        }
        mvc.perform(get("/api/search").param("q", "person").with(signedIn(hr)))
                .andExpect(jsonPath("$.employees", hasSize(8)))
                .andExpect(jsonPath("$.departments", hasSize(5)));
    }

    @Test
    void wildcardsAreLiteralText() throws Exception {
        mvc.perform(get("/api/search").param("q", "%%").with(signedIn(hr)))
                .andExpect(jsonPath("$.employees", hasSize(0)))
                .andExpect(jsonPath("$.departments", hasSize(0)));
        mvc.perform(get("/api/search").param("q", "__").with(signedIn(hr)))
                .andExpect(jsonPath("$.employees", hasSize(0)));
    }

    @Test
    void theQueryMustBeTwoToSixtyCharacters() throws Exception {
        for (String q : new String[] {"", " e ", "x".repeat(61)}) {
            mvc.perform(get("/api/search").param("q", q).with(signedIn(employee)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Enter 2 to 60 characters to search."));
        }
        mvc.perform(get("/api/search").param("q", "x".repeat(60)).with(signedIn(employee)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/search").param("q", "eng")).andExpect(status().isUnauthorized());
    }
}
