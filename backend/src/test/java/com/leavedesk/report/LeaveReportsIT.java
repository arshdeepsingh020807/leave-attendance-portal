package com.leavedesk.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.support.TestData.Person;

/** Exact figures for the leave reports over the November fixture. */
class LeaveReportsIT extends NovemberFixture {

    private static String code(Person person) {
        return person.employee().getEmployeeCode();
    }

    private long type(String code) {
        return jdbc.sql("SELECT id FROM leave_type WHERE code = ?").param(code).query(Long.class).single();
    }

    @Test
    @Tag("REQ-RPT-04")
    void utilisationCountsOnlyTheDaysInsideThePeriod() throws Exception {
        Report report = fortnight(hr, "leave-utilisation");

        // Arjun's earned leave runs 12–17 Nov (4 days stored); only 12 and 13 Nov fall in the period.
        assertThat(report.rows()).containsExactly(
                List.of(code(arjun), "Arjun Mehta", "Engineering", "Sick leave", "0.00", "1.00"),
                List.of(code(arjun), "Arjun Mehta", "Engineering", "Earned leave", "2.00", "0.00"),
                List.of(code(maya), "Maya Iyer", "Engineering", "Casual leave", "1.00", "0.00"),
                List.of(code(zoe), "Zoë Ñúñez", "Engineering", "Casual leave", "1.50", "0.00"));
        assertThat(report.summary()).containsExactly("Employees with leave=3", "Approved days=4.50",
                "Pending days=1.00");
    }

    @Test
    @Tag("REQ-RPT-04")
    void aRequestWhollyInsideUsesItsStoredDays() throws Exception {
        Report month = new Report(report(hr, "leave-utilisation", "month", "2026-11", "employeeId",
                String.valueOf(arjun.employeeId()), "leaveTypeId", String.valueOf(type("EL"))));
        Report longer = new Report(report(hr, "leave-utilisation", "from", FROM, "to", "2026-11-16",
                "employeeId", String.valueOf(arjun.employeeId()), "leaveTypeId", String.valueOf(type("EL"))));

        assertThat(month.column("approvedDays")).containsExactly("4.00");
        // Recounted with the weekend of 14–15 Nov left out: 12, 13 and 16 Nov.
        assertThat(longer.column("approvedDays")).containsExactly("3.00");
        assertThat(longer.json().get("filters").toString()).contains("Earned leave");
    }

    @Test
    @Tag("REQ-RPT-04")
    void aClippedRequestSkipsHolidays() throws Exception {
        holiday(nov(16), "Harvest Day");

        Report longer = new Report(report(hr, "leave-utilisation", "from", FROM, "to", "2026-11-16",
                "employeeId", String.valueOf(arjun.employeeId()), "leaveTypeId", String.valueOf(type("EL"))));

        assertThat(longer.column("approvedDays")).containsExactly("2.00");
    }

    @Test
    @Tag("REQ-RPT-05")
    void balancesListEveryStoredRowForTheYear() throws Exception {
        Report report = new Report(report(hr, "leave-balances", "year", "2026"));

        assertThat(report.rows()).containsExactly(
                List.of(code(arjun), "Arjun Mehta", "Engineering", "Sick leave", "10.00", "0.00", "0.00", "0.00",
                        "1.00", "9.00"),
                List.of(code(arjun), "Arjun Mehta", "Engineering", "Earned leave", "13.75", "5.00", "-1.00", "4.00",
                        "0.00", "13.75"),
                List.of(code(arjun), "Arjun Mehta", "Engineering", "Unpaid leave", "0.00", "0.00", "0.00", "2.00",
                        "0.00", ""),
                List.of(code(dev), "Dev Rao", "Engineering", "Casual leave", "10.00", "0.00", "0.00", "0.00",
                        "0.00", "10.00"),
                List.of(code(maya), "Maya Iyer", "Engineering", "Casual leave", "11.00", "0.00", "0.00", "1.00",
                        "0.00", "10.00"),
                List.of(code(zoe), "Zoë Ñúñez", "Engineering", "Casual leave", "11.00", "0.00", "0.00", "1.50",
                        "0.00", "9.50"));
        assertThat(report.summary()).containsExactly("Balances=6", "Allocated days=55.75", "Used days=8.50",
                "Pending days=1.00", "Available days=52.25");
        assertThat(report.json().get("filters").get(0).get("value").asString()).isEqualTo("2026");
    }

    @Test
    @Tag("REQ-RPT-05")
    void balancesDefaultToTheCurrentYearAndFilterByType() throws Exception {
        Report report = new Report(report(hr, "leave-balances", "leaveTypeId", String.valueOf(type("CL"))));
        Report previous = new Report(report(hr, "leave-balances", "year", "2025"));

        assertThat(report.json().get("from").asString()).isEqualTo("2026-01-01");
        assertThat(report.column("employee")).containsExactly("Dev Rao", "Maya Iyer", "Zoë Ñúñez");
        assertThat(previous.rows()).containsExactly(List.of(code(zoe), "Zoë Ñúñez", "Engineering", "Casual leave",
                "12.00", "0.00", "0.00", "12.00", "0.00", "0.00"));
    }

    @Test
    @Tag("REQ-RPT-09")
    void approvalHistoryUsesTheOrganisationsDay() throws Exception {
        Report report = fortnight(hr, "approval-history");

        assertThat(report.rows()).containsExactly(
                row("2026-11-02 00:15", zoeRejected, zoe, "Zoë Ñúñez", "Casual leave", "2026-11-20", "Submitted",
                        "Employee", "Zoë Ñúñez", "", "Pending manager", ""),
                row("2026-11-03 10:00", arjunEarned, arjun, "Arjun Mehta", "Earned leave", "2026-11-12 to 2026-11-17",
                        "Submitted", "Employee", "Arjun Mehta", "", "Pending manager", ""),
                row("2026-11-03 15:00", arjunEarned, arjun, "Arjun Mehta", "Earned leave", "2026-11-12 to 2026-11-17",
                        "Approved", "Manager", "Maya Iyer", "Pending manager", "Pending HR", "Enjoy the break"),
                row("2026-11-04 11:00", arjunEarned, arjun, "Arjun Mehta", "Earned leave", "2026-11-12 to 2026-11-17",
                        "Approved", "HR", "Hema Rao", "Pending HR", "Approved", ""),
                row("2026-11-08 09:00", arjunSick, arjun, "Arjun Mehta", "Sick leave", "2026-11-09",
                        "Submitted", "Employee", "Arjun Mehta", "", "Pending manager", ""),
                row("2026-11-13 23:30", zoeRejected, zoe, "Zoë Ñúñez", "Casual leave", "2026-11-20", "Rejected",
                        "Manager", "Maya Iyer", "Pending manager", "Rejected by manager",
                        "Team offsite, please reschedule"));
        assertThat(report.summary()).containsExactly("Actions=6", "Requests=3", "Approvals=2", "Rejections=1");
    }

    @Test
    @Tag("REQ-RPT-09")
    void approvalHistoryFiltersByResultingStatusAndShowsHalfDays() throws Exception {
        long half = leave(zoe, "CL", nov(24), nov(24), "SECOND_HALF", "0.5", "CANCELLED");
        approval(half, null, "SYSTEM", "CANCEL", "PENDING_MANAGER", "CANCELLED", "Employee deactivated",
                ist(nov(5), "12:00"));

        Report approved = fortnight(hr, "approval-history", "status", "APPROVED");
        Report cancelled = fortnight(hr, "approval-history", "status", "CANCELLED");

        assertThat(approved.column("actor")).containsExactly("Hema Rao");
        assertThat(approved.json().get("filters").toString()).contains("\"Status\"", "\"Approved\"");
        assertThat(cancelled.rows()).containsExactly(row("2026-11-05 12:00", half, zoe, "Zoë Ñúñez", "Casual leave",
                "2026-11-24 (second half)", "Cancelled", "System", "System", "Pending manager", "Cancelled",
                "Employee deactivated"));
    }

    private List<String> row(String time, long request, Person person, String name, String type, String dates,
            String... rest) {
        List<String> row = new ArrayList<>(List.of(time, String.valueOf(request), code(person), name,
                "Engineering", type, dates));
        row.addAll(Arrays.asList(rest));
        return row;
    }
}
