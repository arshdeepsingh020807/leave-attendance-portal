package com.leavedesk.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import tools.jackson.databind.JsonNode;

@Tag("REQ-DASH-04")
class AdminDashboardIT extends DashboardTest {

    private static final LocalDate JOINED = LocalDate.of(2024, 1, 1);

    private Person admin;
    private Person hr;
    private Department engineering;

    @BeforeEach
    void setUp() {
        at(TODAY, "11:00");
        engineering = data.department("ENG", "Engineering");
        Department sales = data.department("SAL", "Sales");
        Department old = data.department("OLD", "Archive");
        jdbc.sql("UPDATE department SET active = FALSE WHERE id = ?").param(old.getId()).update();
        admin = person(engineering, null, JOINED, "Adam", "Admin", Role.ADMIN);
        hr = person(sales, null, JOINED, "Hema", "Rao", Role.HR);
        Person maya = person(engineering, null, JOINED, "Maya", "Iyer", Role.MANAGER);
        person(engineering, maya, JOINED, "Asha", "Verma");
        Person ben = person(engineering, maya, JOINED, "Ben", "Thomas");
        data.deactivate(ben);
        leaveEmployment(ben, nov(20));
        jdbc.sql("UPDATE department SET head_employee_id = ? WHERE id = ?")
                .params(maya.employeeId(), engineering.getId()).update();

        Instant now = ist(TODAY, "11:00");
        for (int i = 1; i <= 12; i++) {
            String category = List.of("USER", "ORGANIZATION", "SETTINGS").get(i % 3);
            audit(category, "CHANGE_" + i, now.minus(Duration.ofHours(i)));
        }
        audit("EMPLOYEE", "EMPLOYEE_UPDATED", now);
        audit("AUTH", "LOGIN", now.minus(Duration.ofDays(1)));
        audit("AUTH", "LOGIN", now.minus(Duration.ofDays(6)));
        audit("AUTH", "LOGIN", now.minus(Duration.ofDays(7)).plusSeconds(60));
        audit("AUTH", "LOGIN", now.minus(Duration.ofDays(8)));
        audit("AUTH", "LOGIN_FAILED", now.minus(Duration.ofHours(2)));
        audit("AUTH", "LOGIN_FAILED", now.minus(Duration.ofDays(3)));
    }

    private void audit(String category, String action, Instant at) {
        jdbc.sql("""
                        INSERT INTO audit_log (actor_id, actor_label, action, category, summary, created_at)
                        VALUES (?, 'admin@example.com', ?, ?, ?, ?)""")
                .params(admin.userId(), action, category, "Summary of " + action, utc(at)).update();
    }

    @Test
    void summarisesAccountsRolesAndDepartments() throws Exception {
        JsonNode board = dashboard(admin, "admin");

        assertThat(board.at("/accounts/active").asInt()).isEqualTo(4);
        assertThat(board.at("/accounts/inactive").asInt()).isEqualTo(1);
        List<String> roles = new ArrayList<>();
        board.get("usersByRole").forEach(r -> roles.add(r.get("role").asString() + ":" + r.get("name").asString()
                + "=" + r.get("users").asInt()));
        assertThat(roles).containsExactly("EMPLOYEE:Employee=4", "MANAGER:Manager=1", "HR:HR=1",
                "ADMIN:Administrator=1");
        assertThat(board.at("/departments/total").asInt()).isEqualTo(2);
        assertThat(board.at("/departments/withoutHead").asInt()).isEqualTo(1);
        assertThat(board.at("/departments/items/0/name").asString()).isEqualTo("Engineering");
        assertThat(board.at("/departments/items/0/code").asString()).isEqualTo("ENG");
        assertThat(board.at("/departments/items/0/headcount").asInt()).isEqualTo(3);
        assertThat(board.at("/departments/items/0/head/name").asString()).isEqualTo("Maya Iyer");
        assertThat(board.at("/departments/items/1/name").asString()).isEqualTo("Sales");
        assertThat(board.at("/departments/items/1/head").isNull()).isTrue();
        // Adam, Hema and Maya report to nobody; Ben has left.
        assertThat(board.get("employeesWithoutManager").asInt()).isEqualTo(3);
    }

    @Test
    void showsRecentAdministrationAndSignIns() throws Exception {
        JsonNode board = dashboard(admin, "admin");

        List<String> actions = new ArrayList<>();
        board.get("recentActivity").forEach(a -> actions.add(a.get("action").asString()));
        assertThat(actions).containsExactly("CHANGE_1", "CHANGE_2", "CHANGE_3", "CHANGE_4", "CHANGE_5", "CHANGE_6",
                "CHANGE_7", "CHANGE_8", "CHANGE_9", "CHANGE_10");
        assertThat(board.at("/recentActivity/0/category").asString()).isEqualTo("ORGANIZATION");
        assertThat(board.at("/recentActivity/0/actor").asString()).isEqualTo("admin@example.com");
        assertThat(board.at("/recentActivity/0/summary").asString()).isEqualTo("Summary of CHANGE_1");
        assertThat(board.at("/recentActivity/0/createdAt").asString()).isEqualTo("2026-11-25T10:00:00+05:30");
        assertThat(board.at("/signIns/successful").asInt()).isEqualTo(3);
        assertThat(board.at("/signIns/failed").asInt()).isEqualTo(2);
    }

    @Test
    void queriesAreFixed() throws Exception {
        long count = statements(() -> mvc.perform(get("/api/dashboard/admin").with(as(admin)))
                .andExpect(status().isOk()));
        person(engineering, null, JOINED, "Extra", "Person");
        long again = statements(() -> mvc.perform(get("/api/dashboard/admin").with(as(admin)))
                .andExpect(status().isOk()));

        assertThat(again).isEqualTo(count).isEqualTo(4);
    }

    @Test
    @Tag("REQ-RBAC-05")
    void onlyAdministratorsMayOpenIt() throws Exception {
        mvc.perform(get("/api/dashboard/admin").with(as(hr))).andExpect(status().isForbidden());
    }
}
