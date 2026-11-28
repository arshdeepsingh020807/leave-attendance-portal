package com.leavedesk.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import jakarta.persistence.EntityManagerFactory;

@Tag("REQ-EMP-02")
class EmployeeDirectoryIT extends SignedInIntegrationTest {

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Department engineering;
    private Department sales;
    private Person hr;
    private Person manager;
    private Person asha;
    private Person ravi;
    private Person leaver;

    @BeforeEach
    void setUp() {
        engineering = data.department("ENG", "Engineering");
        sales = data.department("SAL", "Sales");
        hr = data.employee(sales, null, Role.HR);
        manager = data.employee(engineering, null, Role.MANAGER);
        asha = data.employee(engineering, manager);
        ravi = data.employee(sales, manager);
        leaver = data.employee(engineering, null);
        rename(hr, "Hema", "Rao");
        rename(manager, "Mohan", "Das");
        rename(asha, "Asha", "Verma");
        rename(ravi, "Ravi", "Kumar_100%");
        rename(leaver, "Lena", "Out");
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(leaver.employeeId()).update();
    }

    private void rename(Person person, String first, String last) {
        jdbc.sql("UPDATE employee SET first_name = ?, last_name = ? WHERE id = ?")
                .params(first, last, person.employeeId()).update();
    }

    @Test
    void listsActiveEmployeesByNameWithDepartmentAndManager() throws Exception {
        mvc.perform(get("/api/employees").with(signedIn(asha)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].name", contains("Asha Verma", "Hema Rao", "Mohan Das", "Ravi Kumar_100%")))
                .andExpect(jsonPath("$.items[0].id").value(asha.employeeId()))
                .andExpect(jsonPath("$.items[0].employeeCode").value(asha.employee().getEmployeeCode()))
                .andExpect(jsonPath("$.items[0].email").value(asha.email()))
                .andExpect(jsonPath("$.items[0].designation").value("Engineer"))
                .andExpect(jsonPath("$.items[0].department.id").value(engineering.getId()))
                .andExpect(jsonPath("$.items[0].department.name").value("Engineering"))
                .andExpect(jsonPath("$.items[0].manager.id").value(manager.employeeId()))
                .andExpect(jsonPath("$.items[0].manager.name").value("Mohan Das"))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.items[0].joiningDate").value("2024-01-01"))
                .andExpect(jsonPath("$.items[1].manager").isEmpty())
                .andExpect(jsonPath("$.totalItems").value(4));
    }

    @Test
    void searchesNameEmailAndCodeIgnoringCase() throws Exception {
        mvc.perform(get("/api/employees").param("q", "ASHA ver").with(signedIn(ravi)))
                .andExpect(jsonPath("$.items[*].name", contains("Asha Verma")));
        mvc.perform(get("/api/employees").param("q", ravi.email().toUpperCase()).with(signedIn(ravi)))
                .andExpect(jsonPath("$.items[*].name", contains("Ravi Kumar_100%")));
        mvc.perform(get("/api/employees").param("q", manager.employee().getEmployeeCode().toLowerCase())
                        .with(signedIn(ravi)))
                .andExpect(jsonPath("$.items[*].name", contains("Mohan Das")));
    }

    @Test
    @Tag("REQ-RBAC-07")
    void wildcardsInTheSearchAreLiteral() throws Exception {
        mvc.perform(get("/api/employees").param("q", "_100%").with(signedIn(ravi)))
                .andExpect(jsonPath("$.items[*].name", contains("Ravi Kumar_100%")));
        mvc.perform(get("/api/employees").param("q", "%").with(signedIn(ravi)))
                .andExpect(jsonPath("$.items[*].name", contains("Ravi Kumar_100%")));
        mvc.perform(get("/api/employees").param("q", "a_h").with(signedIn(ravi)))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void filtersByDepartmentAndManager() throws Exception {
        mvc.perform(get("/api/employees").param("departmentId", sales.getId().toString()).with(signedIn(asha)))
                .andExpect(jsonPath("$.items[*].name", contains("Hema Rao", "Ravi Kumar_100%")));
        mvc.perform(get("/api/employees").param("managerId", String.valueOf(manager.employeeId()))
                        .param("departmentId", engineering.getId().toString()).with(signedIn(asha)))
                .andExpect(jsonPath("$.items[*].name", contains("Asha Verma")));
    }

    @Test
    @Tag("REQ-RBAC-02")
    void inactiveEmployeesAreListedOnlyForThoseWhoMayViewEveryone() throws Exception {
        mvc.perform(get("/api/employees").param("status", "INACTIVE").with(signedIn(hr)))
                .andExpect(jsonPath("$.items[*].name", contains("Lena Out")))
                .andExpect(jsonPath("$.items[0].status").value("INACTIVE"));
        mvc.perform(get("/api/employees").param("status", "ALL").with(signedIn(hr)))
                .andExpect(jsonPath("$.totalItems").value(5));
        for (Person caller : new Person[] {asha, manager}) {
            mvc.perform(get("/api/employees").param("status", "INACTIVE").with(signedIn(caller)))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/employees").param("status", "ALL").with(signedIn(caller)))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/employees").with(signedIn(asha)))
                .andExpect(jsonPath("$.items[*].name", not(hasItem("Lena Out"))));
    }

    @Test
    void sortsOnWhitelistedFieldsAndPages() throws Exception {
        jdbc.sql("UPDATE employee SET joining_date = DATE '2020-01-01' + (id::int) WHERE TRUE").update();
        mvc.perform(get("/api/employees").param("sort", "joiningDate,desc").param("size", "3").with(signedIn(asha)))
                .andExpect(jsonPath("$.items[*].name", contains("Ravi Kumar_100%", "Asha Verma", "Mohan Das")))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/employees").param("sort", "department").param("page", "1").param("size", "2")
                        .with(signedIn(asha)))
                .andExpect(jsonPath("$.items[*].name", contains("Ravi Kumar_100%", "Hema Rao")));
        mvc.perform(get("/api/employees").param("sort", "code,desc").with(signedIn(asha)))
                .andExpect(jsonPath("$.items[0].name").value("Ravi Kumar_100%"));
        mvc.perform(get("/api/employees").param("sort", "phone").with(signedIn(asha)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(get("/api/employees").param("status", "GONE").with(signedIn(asha)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theDirectoryNeedsSignIn() throws Exception {
        mvc.perform(get("/api/employees")).andExpect(status().isUnauthorized());
    }

    @Test
    void theDirectoryUsesAFixedNumberOfQueriesWhateverThePageHolds() throws Exception {
        long small = statementsFor(() -> mvc.perform(get("/api/employees").param("size", "3").with(signedIn(hr))));
        for (int i = 0; i < 12; i++) {
            data.employee(i % 2 == 0 ? engineering : sales, i % 3 == 0 ? manager : null);
        }
        long large = statementsFor(() -> mvc.perform(get("/api/employees").param("size", "10").with(signedIn(hr))));
        assertThat(large).isEqualTo(small).isLessThanOrEqualTo(3);
    }

    private long statementsFor(ThrowingRunnable request) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            request.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
