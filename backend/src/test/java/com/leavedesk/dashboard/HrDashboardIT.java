package com.leavedesk.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** Today is Wednesday 25 November; the week so far is Monday 23 to today. */
@Tag("REQ-DASH-03")
class HrDashboardIT extends DashboardTest {

    private static final LocalDate JOINED = LocalDate.of(2024, 1, 1);

    private Department engineering;
    private Department sales;
    private Person hr;
    private Person maya;
    private Person asha;
    private Person admin;

    @BeforeEach
    void setUp() {
        at(TODAY, "11:00");
        engineering = data.department("ENG", "Engineering");
        sales = data.department("SAL", "Sales");
        data.department("LEG", "Legal");
        Department people = data.department("PPL", "People");
        hr = person(people, null, JOINED, "Hema", "Rao", Role.HR);
        maya = person(engineering, null, JOINED, "Maya", "Iyer", Role.MANAGER);
        asha = person(engineering, maya, JOINED, "Asha", "Verma");
        Person ben = person(engineering, maya, JOINED, "Ben", "Thomas");
        Person chen = person(sales, null, LocalDate.of(2026, 3, 10), "Chen", "Li");
        Person dev = person(engineering, maya, JOINED, "Dev", "Rao");
        leaveEmployment(dev, LocalDate.of(2026, 6, 30));
        admin = data.employee(people, null, Role.ADMIN);
        leaveEmployment(admin, LocalDate.of(2025, 11, 30));

        record(asha, nov(23), "10:00", "18:30", "PRESENT", true, false);
        record(asha, nov(24), "09:30", null, null, false, false);
        record(asha, TODAY, "09:50", null, null, true, false);
        record(asha, LocalDate.of(2026, 10, 15), "09:30", null, null, false, false);
        record(dev, LocalDate.of(2026, 6, 29), "09:30", null, null, false, false);
        present(ben, nov(23));
        present(chen, nov(23), nov(24));
        correction(asha, nov(24), "PENDING");
        correction(chen, nov(20), "APPROVED");

        leave(ben, "CL", TODAY, TODAY, "FULL_DAY", "1", "APPROVED");
        leave(asha, "EL", LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 6), "FULL_DAY", "2", "APPROVED");
        leave(asha, "CL", LocalDate.of(2025, 12, 1), LocalDate.of(2025, 12, 1), "FULL_DAY", "1", "APPROVED");
        leave(chen, "CL", nov(27), nov(27), "FULL_DAY", "1", "PENDING_HR");
        leave(chen, "SL", dec(14), dec(14), "FULL_DAY", "1", "PENDING_HR");
        leave(maya, "CL", nov(10), nov(10), "FULL_DAY", "1", "REJECTED_BY_MANAGER");
        leave(maya, "EL", LocalDate.of(2026, 10, 30), nov(2), "FULL_DAY", "2", "CANCELLED");
        holiday(dec(25), "Christmas");
    }

    @Test
    void countsTodayAcrossTheOrganisation() throws Exception {
        JsonNode board = dashboard(hr, "hr");

        assertThat(board.get("activeEmployees").asInt()).isEqualTo(5);
        assertThat(board.at("/today/present").asInt()).isEqualTo(1);
        assertThat(board.at("/today/onLeave").asInt()).isEqualTo(1);
        assertThat(board.at("/today/absent").asInt()).isZero();
        assertThat(board.at("/today/notCheckedIn").asInt()).isEqualTo(3);
        assertThat(board.at("/today/late").asInt()).isEqualTo(1);
        assertThat(board.get("pendingHrApprovals").asInt()).isEqualTo(2);
        assertThat(board.get("pendingCorrections").asInt()).isEqualTo(1);
        assertThat(board.at("/exceptions/lateToday").asInt()).isEqualTo(1);
        assertThat(board.at("/exceptions/lateThisWeek").asInt()).isEqualTo(2);
        assertThat(board.at("/exceptions/missingCheckoutsThisWeek").asInt()).isEqualTo(1);
        // Asha's open days on 15 Oct and 24 Nov; Dev's open day does not count because he has left.
        assertThat(board.at("/exceptions/openMissingCheckouts").asInt()).isEqualTo(2);
        assertThat(board.at("/upcomingHolidays/0/name").asString()).isEqualTo("Christmas");
    }

    @Test
    void breaksTodayDownByDepartment() throws Exception {
        List<String> departments = new ArrayList<>();
        dashboard(hr, "hr").get("departments").forEach(d -> departments.add(d.get("name").asString() + ":"
                + d.get("headcount").asInt() + ":" + d.at("/today/present").asInt() + "/"
                + d.at("/today/onLeave").asInt() + "/" + d.at("/today/notCheckedIn").asInt() + "/"
                + d.at("/today/late").asInt()));

        assertThat(departments).containsExactly("Engineering:3:1/1/1/1", "Legal:0:0/0/0/0", "People:1:0/0/1/0",
                "Sales:1:0/0/1/0");
    }

    @Test
    void summarisesLeaveByTypeAndStatus() throws Exception {
        JsonNode board = dashboard(hr, "hr");

        List<String> types = new ArrayList<>();
        board.get("leaveByType").forEach(t -> types.add(t.get("code").asString() + "=" + text(t.get("approvedDays"))));
        assertThat(types).containsExactly("CL=1.00", "SL=0.00", "EL=2.00", "CO=0.00", "UL=0.00");
        List<String> statuses = new ArrayList<>();
        board.get("leaveByStatus").forEach(s -> statuses.add(s.get("status").asString() + "=" + s.get("requests")
                .asInt()));
        assertThat(statuses).containsExactly("PENDING_MANAGER=0", "PENDING_HR=1", "APPROVED=1",
                "REJECTED_BY_MANAGER=1", "REJECTED_BY_HR=0", "CANCELLED=1");
    }

    @Test
    void tracksTheWorkforceOverTwelveMonths() throws Exception {
        List<String> workforce = new ArrayList<>();
        dashboard(hr, "hr").get("workforce").forEach(w -> workforce.add(w.get("month").asString() + ":"
                + w.get("headcount").asInt() + "/" + w.get("joiners").asInt() + "/" + w.get("leavers").asInt()));

        assertThat(workforce).hasSize(12);
        assertThat(workforce.getFirst()).isEqualTo("2025-12:5/0/0");
        assertThat(workforce).contains("2026-03:6/1/0", "2026-06:6/0/1", "2026-07:5/0/0");
        assertThat(workforce.getLast()).isEqualTo("2026-11:5/0/0");
    }

    @Test
    void queriesDoNotGrowWithTheOrganisation() throws Exception {
        long small = statements(() -> mvc.perform(get("/api/dashboard/hr").with(as(hr))).andExpect(status().isOk()));
        for (int i = 0; i < 4; i++) {
            Person extra = person(sales, null, JOINED, "Extra", "Person" + i);
            record(extra, TODAY, "09:30", null, null, false, false);
        }
        long large = statements(() -> mvc.perform(get("/api/dashboard/hr").with(as(hr))).andExpect(status().isOk()));

        assertThat(large).isEqualTo(small).isLessThanOrEqualTo(10);
    }

    @Test
    @Tag("REQ-RBAC-05")
    void onlyHrMayOpenIt() throws Exception {
        mvc.perform(get("/api/dashboard/hr").with(as(maya))).andExpect(status().isForbidden());
        mvc.perform(get("/api/dashboard/hr").with(as(asha))).andExpect(status().isForbidden());
        Person activeAdmin = data.employee(engineering, null, Role.ADMIN);
        mvc.perform(get("/api/dashboard/hr").with(as(activeAdmin))).andExpect(status().isForbidden());
    }
}
