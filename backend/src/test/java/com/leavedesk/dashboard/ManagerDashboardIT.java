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

/**
 * Maya manages Asha (in, late), Ben (on leave today and tomorrow) and Chen (not in yet); Dev left last month. Today is
 * Wednesday 25 November.
 */
@Tag("REQ-DASH-02")
class ManagerDashboardIT extends DashboardTest {

    private static final LocalDate JOINED = LocalDate.of(2024, 1, 1);

    private Department engineering;
    private Person maya;
    private Person asha;
    private Person ben;
    private Person chen;
    private long benToday;
    private long chenMonday;

    @BeforeEach
    void setUp() {
        at(TODAY, "11:00");
        engineering = data.department("ENG", "Engineering");
        maya = person(engineering, null, JOINED, "Maya", "Iyer", Role.MANAGER);
        asha = person(engineering, maya, JOINED, "Asha", "Verma");
        ben = person(engineering, maya, JOINED, "Ben", "Thomas");
        chen = person(engineering, maya, JOINED, "Chen", "Li");
        Person dev = person(engineering, maya, JOINED, "Dev", "Rao");
        leaveEmployment(dev, LocalDate.of(2026, 10, 31));
        Person outsider = person(engineering, null, JOINED, "Omar", "Khan");

        record(asha, TODAY, "09:50", null, null, true, false);
        record(asha, nov(20), "09:30", "18:30", "PRESENT", false, false);
        benToday = leave(ben, "CL", TODAY, nov(26), "FULL_DAY", "2", "APPROVED");
        chenMonday = leave(chen, "SL", nov(23), nov(23), "FULL_DAY", "1", "APPROVED");
        leave(asha, "CL", nov(26), nov(26), "FIRST_HALF", "0.5", "PENDING_HR");
        long first = leave(chen, "EL", dec(8), dec(9), "FULL_DAY", "2", "PENDING_MANAGER");
        long second = leave(ben, "CL", dec(7), dec(7), "FULL_DAY", "1", "PENDING_MANAGER");
        submittedAt(first, ist(nov(20), "09:00"));
        submittedAt(second, ist(nov(22), "09:00"));
        leave(outsider, "CL", dec(7), dec(7), "FULL_DAY", "1", "PENDING_MANAGER");
        leave(dev, "CL", nov(26), nov(26), "FULL_DAY", "1", "CANCELLED");

        for (int i = 1; i <= 6; i++) {
            approval(benToday, maya, "MANAGER", "APPROVE", "PENDING_MANAGER", "PENDING_HR", "Note " + i,
                    ist(nov(10 + i), "12:00"));
        }
        long own = leave(maya, "CL", dec(18), dec(18), "FULL_DAY", "1", "PENDING_HR");
        approval(own, maya, "EMPLOYEE", "SUBMIT", null, "PENDING_HR", null, ist(nov(24), "12:00"));
    }

    @Test
    void countsTodaysTeamAndWhoIsAway() throws Exception {
        JsonNode board = dashboard(maya, "manager");

        assertThat(board.get("teamSize").asInt()).isEqualTo(3);
        assertThat(board.at("/today/present").asInt()).isEqualTo(1);
        assertThat(board.at("/today/onLeave").asInt()).isEqualTo(1);
        assertThat(board.at("/today/absent").asInt()).isZero();
        assertThat(board.at("/today/notCheckedIn").asInt()).isEqualTo(1);
        assertThat(board.at("/today/late").asInt()).isEqualTo(1);
        assertThat(ids(board.get("onLeaveToday"), "requestId")).containsExactly(benToday);
        assertThat(board.at("/onLeaveToday/0/name").asString()).isEqualTo("Ben Thomas");
        assertThat(board.at("/onLeaveToday/0/leaveType").asString()).isEqualTo("Casual leave");
        assertThat(board.at("/onLeaveToday/0/endDate").asString()).isEqualTo("2026-11-26");
        assertThat(ids(board.get("onLeaveThisWeek"), "requestId")).containsExactly(chenMonday, benToday);
    }

    @Test
    void listsPendingApprovalsOldestFirst() throws Exception {
        JsonNode pending = dashboard(maya, "manager").get("pendingApprovals");

        assertThat(pending.get("count").asInt()).isEqualTo(2);
        assertThat(pending.at("/items/0/employeeName").asString()).isEqualTo("Chen Li");
        assertThat(pending.at("/items/0/startDate").asString()).isEqualTo("2026-12-08");
        assertThat(text(pending.at("/items/0/days"))).isEqualTo("2.00");
        assertThat(pending.at("/items/0/submittedAt").asString()).isEqualTo("2026-11-20T09:00:00+05:30");
        assertThat(pending.at("/items/1/employeeName").asString()).isEqualTo("Ben Thomas");
    }

    @Test
    @Tag("REQ-WF-08")
    void flagsOverlappingLeaveInTheNextThirtyDays() throws Exception {
        JsonNode overlaps = dashboard(maya, "manager").get("overlaps");

        // Ben is away 25–26 Nov and Asha has asked for the morning of 26 Nov.
        assertThat(overlaps.size()).isEqualTo(1);
        assertThat(overlaps.at("/0/from").asString()).isEqualTo("2026-11-26");
        assertThat(overlaps.at("/0/to").asString()).isEqualTo("2026-11-26");
        assertThat(overlaps.at("/0/peak").asInt()).isEqualTo(2);
        List<String> members = new ArrayList<>();
        overlaps.at("/0/members").forEach(m -> members.add(m.get("name").asString() + ":" + m.get("status")
                .asString()));
        assertThat(members).containsExactly("Ben Thomas:APPROVED", "Asha Verma:PENDING_HR");
    }

    @Test
    void showsThirtyDaysOfTeamAttendanceAndMyRecentDecisions() throws Exception {
        JsonNode board = dashboard(maya, "manager");
        JsonNode trend = board.get("trend");

        assertThat(trend.size()).isEqualTo(30);
        assertThat(trend.at("/0/date").asString()).isEqualTo("2026-10-27");
        assertThat(trend.at("/29/date").asString()).isEqualTo("2026-11-25");
        assertThat(trend.at("/29/attended").asInt()).isEqualTo(1);
        assertThat(trend.at("/29/onLeave").asInt()).isEqualTo(1);
        assertThat(text(trend.at("/29/rate"))).isEqualTo("100.0");
        assertThat(trend.at("/24/date").asString()).isEqualTo("2026-11-20");
        assertThat(text(trend.at("/24/rate"))).isEqualTo("33.3");
        assertThat(trend.at("/26/rate").isNull()).isTrue();
        assertThat(trend.at("/28/absent").asInt()).isEqualTo(3);

        JsonNode activity = board.get("recentActivity");
        assertThat(activity.size()).isEqualTo(5);
        assertThat(activity.at("/0/remarks").asString()).isEqualTo("Note 6");
        assertThat(activity.at("/4/remarks").asString()).isEqualTo("Note 2");
        assertThat(activity.at("/0/action").asString()).isEqualTo("APPROVE");
        assertThat(activity.at("/0/toStatus").asString()).isEqualTo("PENDING_HR");
        assertThat(activity.at("/0/employeeName").asString()).isEqualTo("Ben Thomas");
    }

    @Test
    void queriesDoNotGrowWithTheTeam() throws Exception {
        long small = statements(() -> mvc.perform(get("/api/dashboard/manager").with(as(maya)))
                .andExpect(status().isOk()));
        for (int i = 0; i < 4; i++) {
            Person extra = person(engineering, maya, JOINED, "Extra", "Member" + i);
            record(extra, TODAY, "09:30", null, null, false, false);
            leave(extra, "CL", dec(1 + i), dec(1 + i), "FULL_DAY", "1", "PENDING_MANAGER");
        }
        long large = statements(() -> mvc.perform(get("/api/dashboard/manager").with(as(maya)))
                .andExpect(status().isOk()));

        assertThat(large).isEqualTo(small).isLessThanOrEqualTo(12);
    }

    @Test
    @Tag("REQ-RBAC-05")
    void onlyManagersMayOpenIt() throws Exception {
        mvc.perform(get("/api/dashboard/manager").with(as(asha))).andExpect(status().isForbidden());
    }

    private static List<Long> ids(JsonNode items, String field) {
        List<Long> ids = new ArrayList<>();
        items.forEach(item -> ids.add(item.get(field).asLong()));
        return ids;
    }
}
