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

@Tag("REQ-DASH-01")
class EmployeeDashboardIT extends DashboardTest {

    private Department engineering;
    private Person manager;
    private Person asha;
    private final List<Long> requests = new ArrayList<>();

    @BeforeEach
    void setUp() {
        at(TODAY, "11:00");
        engineering = data.department("ENG", "Engineering");
        manager = person(engineering, null, LocalDate.of(2024, 1, 1), "Maya", "Iyer", Role.MANAGER);
        asha = person(engineering, manager, LocalDate.of(2024, 1, 1), "Asha", "Verma");
        record(asha, LocalDate.of(2026, 10, 1), "09:30", "18:30", "PRESENT", false, false);
        record(asha, LocalDate.of(2026, 10, 2), "10:00", "18:00", "PRESENT", true, true);
        record(asha, nov(23), "09:30", "18:30", "PRESENT", false, false);
        record(asha, TODAY, "09:50", null, null, true, false);

        balance(asha, "CL", 2026, "11", "0", "0", "1", "0.5");
        balance(asha, "UL", 2026, "0", "0", "0", "2", "0");
        balance(asha, "SL", 2025, "10", "0", "0", "3", "0");

        String[][] leave = {{"2026-10-05", "APPROVED"}, {"2026-10-12", "CANCELLED"}, {"2026-11-03", "APPROVED"},
                {"2026-12-01", "PENDING_MANAGER"}, {"2026-12-07", "PENDING_HR"}, {"2026-12-14", "REJECTED_BY_HR"}};
        for (int i = 0; i < leave.length; i++) {
            LocalDate date = LocalDate.parse(leave[i][0]);
            long id = leave(asha, "CL", date, date, "FULL_DAY", "1", leave[i][1]);
            submittedAt(id, ist(nov(1).plusDays(i), "09:00"));
            requests.add(id);
        }
        correction(asha, nov(24), "PENDING");
        correction(asha, nov(20), "REJECTED");

        for (String date : List.of("2026-11-20", "2026-12-25", "2027-01-01", "2027-01-26", "2027-03-04",
                "2027-04-14", "2027-05-01")) {
            holiday(LocalDate.parse(date), "Holiday " + date);
        }
        for (int i = 1; i <= 6; i++) {
            notify(asha, i, i <= 2);
        }
        notify(manager, 7, false);
    }

    private void notify(Person person, int n, boolean read) {
        jdbc.sql("""
                        INSERT INTO notification (user_id, type, title, body, link, dedupe_key, read_at, created_at)
                        VALUES (?, 'LEAVE_APPROVED', ?, 'Body', '/leave', ?, ?, ?)""")
                .params(person.userId(), "Note " + n, "test:" + n, read ? utc(ist(nov(n), "10:00")) : null,
                        utc(ist(nov(n), "09:00")))
                .update();
    }

    @Test
    void showsTodayTheMonthAndTheTrend() throws Exception {
        JsonNode board = dashboard(asha, "employee");

        assertThat(board.at("/today/workDate").asString()).isEqualTo("2026-11-25");
        assertThat(board.at("/today/record/status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(board.at("/today/canCheckOut").asBoolean()).isTrue();
        assertThat(board.at("/month/month").asString()).isEqualTo("2026-11");
        // 21 weekdays less the holiday on 20 Nov. Of the past empty ones (2–19 and 24 Nov), 3 Nov is approved
        // leave, leaving 14 absent; 26, 27 and 30 Nov are still to come.
        assertThat(board.at("/month/summary/workingDays").asInt()).isEqualTo(20);
        assertThat(board.at("/month/summary/present").asInt()).isEqualTo(1);
        assertThat(board.at("/month/summary/absent").asInt()).isEqualTo(14);
        assertThat(text(board.at("/month/summary/leaveDays"))).isEqualTo("1.0");
        assertThat(board.at("/month/summary/late").asInt()).isEqualTo(1);
        List<String> trend = new ArrayList<>();
        board.get("trend").forEach(point -> trend.add(point.get("month").asString() + ":"
                + point.get("daysAttended").asInt() + "/" + point.get("late").asInt() + "/"
                + point.get("averageWorkedMinutes").asInt()));
        assertThat(trend).containsExactly("2026-06:0/0/0", "2026-07:0/0/0", "2026-08:0/0/0", "2026-09:0/0/0",
                "2026-10:2/1/510", "2026-11:2/1/540");
    }

    @Test
    void showsOnlyStoredBalancesForThisYear() throws Exception {
        JsonNode balances = dashboard(asha, "employee").get("balances");

        assertThat(balances.size()).isEqualTo(2);
        assertThat(balances.at("/0/code").asString()).isEqualTo("CL");
        assertThat(balances.at("/0/name").asString()).isEqualTo("Casual leave");
        assertThat(balances.at("/0/color").asString()).isEqualTo("#2563eb");
        assertThat(text(balances.at("/0/allocated"))).isEqualTo("11.00");
        assertThat(text(balances.at("/0/used"))).isEqualTo("1.00");
        assertThat(text(balances.at("/0/pending"))).isEqualTo("0.50");
        assertThat(text(balances.at("/0/available"))).isEqualTo("9.50");
        assertThat(balances.at("/1/code").asString()).isEqualTo("UL");
        assertThat(balances.at("/1/available").isNull()).isTrue();
    }

    @Test
    void listsRecentRequestsHolidaysNotificationsAndPendingItems() throws Exception {
        JsonNode board = dashboard(asha, "employee");

        List<Long> recent = new ArrayList<>();
        board.get("recentRequests").forEach(item -> recent.add(item.get("id").asLong()));
        assertThat(recent).containsExactly(requests.get(5), requests.get(4), requests.get(3), requests.get(2),
                requests.get(1));
        assertThat(board.at("/recentRequests/0/status").asString()).isEqualTo("REJECTED_BY_HR");
        assertThat(board.at("/recentRequests/0/leaveType").asString()).isEqualTo("Casual leave");
        assertThat(board.at("/recentRequests/0/submittedAt").asString()).isEqualTo("2026-11-06T09:00:00+05:30");
        assertThat(text(board.at("/recentRequests/0/days"))).isEqualTo("1.00");

        List<String> holidays = new ArrayList<>();
        board.get("upcomingHolidays").forEach(h -> holidays.add(h.get("date").asString()));
        assertThat(holidays).containsExactly("2026-12-25", "2027-01-01", "2027-01-26", "2027-03-04", "2027-04-14");
        assertThat(board.at("/upcomingHolidays/0/type").asString()).isEqualTo("PUBLIC");

        List<String> titles = new ArrayList<>();
        board.get("notifications").forEach(n -> titles.add(n.get("title").asString() + ":" + n.get("read")));
        assertThat(titles).containsExactly("Note 6:false", "Note 5:false", "Note 4:false", "Note 3:false",
                "Note 2:true");
        assertThat(board.get("unreadNotifications").asInt()).isEqualTo(4);
        assertThat(board.at("/pending/leaveRequests").asInt()).isEqualTo(2);
        assertThat(board.at("/pending/corrections").asInt()).isEqualTo(1);
    }

    @Test
    void aNewEmployeeHasAnEmptyButValidDashboard() throws Exception {
        Person joiner = person(engineering, manager, nov(23), "New", "Joiner");

        JsonNode board = dashboard(joiner, "employee");

        assertThat(board.get("balances").size()).isZero();
        assertThat(board.get("recentRequests").size()).isZero();
        assertThat(board.get("notifications").size()).isZero();
        assertThat(board.at("/month/summary/workingDays").asInt()).isEqualTo(6);
        assertThat(board.at("/today/record").isNull()).isTrue();
    }

    @Test
    void queriesDoNotGrowWithHistory() throws Exception {
        long before = statements(() -> mvc.perform(get("/api/dashboard/employee").with(as(asha)))
                .andExpect(status().isOk()));
        for (int day = 2; day <= 20; day++) {
            if (nov(day).getDayOfWeek().getValue() < 6) {
                record(asha, nov(day), "09:30", "18:30", "PRESENT", false, false);
            }
        }
        leave(asha, "SL", dec(21), dec(21), "FULL_DAY", "1", "PENDING_MANAGER");
        long after = statements(() -> mvc.perform(get("/api/dashboard/employee").with(as(asha)))
                .andExpect(status().isOk()));

        assertThat(after).isEqualTo(before).isLessThanOrEqualTo(14);
    }

    @Test
    void requiresSignIn() throws Exception {
        mvc.perform(get("/api/dashboard/employee")).andExpect(status().isUnauthorized());
    }
}
