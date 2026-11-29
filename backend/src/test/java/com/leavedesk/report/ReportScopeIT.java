package com.leavedesk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-RPT-12")
class ReportScopeIT extends NovemberFixture {

    private static final String ID = "employeeId";

    @Test
    @Tag("REQ-RBAC-03")
    void managersSeeThemselvesAndDirectReportsOnly() throws Exception {
        Report report = fortnight(maya, "monthly-attendance");

        // Farah is an inactive report with no activity in the period, so she is not listed.
        assertThat(report.column("employee")).containsExactly("Arjun Mehta", "Dev Rao", "Maya Iyer", "Zoë Ñúñez");
        assertThat(report.json().get("filters").get(1).get("value").asString())
                .isEqualTo("Me and my direct reports");
        assertThat(fortnight(maya, "department-summary").column("department")).containsExactly("Engineering");
        assertThat(fortnight(maya, "approval-history").summary()).contains("Actions=6");
        assertThat(fortnight(maya, "late-arrivals").column("employee"))
                .containsExactly("Zoë Ñúñez", "Zoë Ñúñez", "Arjun Mehta");
        assertThat(new Report(report(maya, "leave-balances")).column("employee"))
                .containsExactly("Arjun Mehta", "Arjun Mehta", "Arjun Mehta", "Dev Rao", "Maya Iyer", "Zoë Ñúñez");
    }

    @Test
    @Tag("REQ-RBAC-03")
    void managersCannotReachOutsideTheirTeam() throws Exception {
        for (String type : List.of("monthly-attendance", "employee-attendance", "leave-utilisation")) {
            mvc.perform(request(type, ID, String.valueOf(carla.employeeId())).with(as(maya)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        mvc.perform(request("monthly-attendance", "departmentId", String.valueOf(sales.getId())).with(as(maya)))
                .andExpect(status().isForbidden());
        mvc.perform(request("monthly-attendance", ID, "999999").with(as(maya))).andExpect(status().isForbidden());
        mvc.perform(request("monthly-attendance", "departmentId", "999999").with(as(maya)))
                .andExpect(status().isForbidden());
        assertThat(fortnight(maya, "monthly-attendance", "departmentId", String.valueOf(engineering.getId()))
                .column("employee")).hasSize(4);
        assertThat(fortnight(maya, "employee-attendance", ID, String.valueOf(dev.employeeId())).rows()).hasSize(12);
    }

    @Test
    @Tag("REQ-RBAC-02")
    void employeesSeeOnlyTheirOwnData() throws Exception {
        assertThat(fortnight(zoe, "monthly-attendance").column("employee")).containsExactly("Zoë Ñúñez");
        assertThat(fortnight(zoe, "working-hours").column("employee")).containsExactly("Zoë Ñúñez");
        assertThat(fortnight(zoe, "leave-utilisation").column("employee")).containsExactly("Zoë Ñúñez");
        assertThat(new Report(report(zoe, "leave-balances", "year", "2026")).column("employee"))
                .containsExactly("Zoë Ñúñez");
        Report own = fortnight(zoe, "employee-attendance");
        assertThat(own.json().get("filters").toString()).contains("Zoë Ñúñez");
        assertThat(fortnight(zoe, "monthly-attendance", "departmentId", String.valueOf(engineering.getId()))
                .column("employee")).containsExactly("Zoë Ñúñez");

        mvc.perform(request("employee-attendance", ID, String.valueOf(arjun.employeeId())).with(as(zoe)))
                .andExpect(status().isForbidden());
        mvc.perform(request("monthly-attendance", "departmentId", String.valueOf(sales.getId())).with(as(zoe)))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"department-summary", "absenteeism", "late-arrivals", "approval-history"})
    @Tag("REQ-RBAC-05")
    void employeesCannotRunTeamReports(String type) throws Exception {
        mvc.perform(request(type).with(as(zoe))).andExpect(status().isForbidden());
    }

    @Test
    void organisationUsersSeeEveryoneAndGetNotFoundForUnknownIds() throws Exception {
        assertThat(fortnight(admin, "monthly-attendance").rows()).hasSize(7);
        mvc.perform(request("monthly-attendance", ID, "999999").with(as(hr)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(request("monthly-attendance", "departmentId", "999999").with(as(hr)))
                .andExpect(status().isNotFound());
        mvc.perform(request("leave-utilisation", "leaveTypeId", "999999").with(as(hr)))
                .andExpect(status().isNotFound());
    }

    @Test
    @Tag("REQ-RBAC-05")
    void callersWithoutReportPermissionsAreRefused() throws Exception {
        AuthenticatedUser none = new AuthenticatedUser(zoe.userId(), zoe.employeeId(), zoe.email(), "No access",
                Set.of(Role.EMPLOYEE), EnumSet.of(Permission.TEAM_VIEW), true, null);
        mvc.perform(request("monthly-attendance").with(as(none))).andExpect(status().isForbidden());
        mvc.perform(get("/api/reports").with(as(none))).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(request("monthly-attendance")).andExpect(status().isUnauthorized());
        mvc.perform(request("payroll").with(as(hr))).andExpect(status().isNotFound());
    }

    @Test
    void theCatalogueListsWhatTheCallerMayRun() throws Exception {
        mvc.perform(get("/api/reports").with(as(zoe)))
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].key").value("monthly-attendance"))
                .andExpect(jsonPath("$[0].title").value("Monthly attendance report"))
                .andExpect(jsonPath("$[0].filters[0]").value("PERIOD"));
        mvc.perform(get("/api/reports").with(as(maya))).andExpect(jsonPath("$.length()").value(9));
        mvc.perform(get("/api/reports").with(as(hr)))
                .andExpect(jsonPath("$[8].key").value("approval-history"))
                .andExpect(jsonPath("$[8].filters.length()").value(5));
    }

    @Test
    void inactiveEmployeesAppearOnlyWithActivity() throws Exception {
        Person late = person(engineering, maya, nov(2), "Kiran", "Das");
        leaveEmployment(late, nov(20));

        assertThat(fortnight(hr, "working-hours").column("employee")).doesNotContain("Kiran Das", "Farah Khan");
        leave(late, "CL", nov(3), nov(3), "FULL_DAY", "1", "APPROVED");
        assertThat(fortnight(hr, "working-hours").column("employee")).contains("Kiran Das");
    }
}
