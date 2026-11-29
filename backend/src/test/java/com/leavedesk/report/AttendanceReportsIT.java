package com.leavedesk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.support.TestData.Person;

import tools.jackson.databind.JsonNode;

/** Exact figures for the attendance reports over the November fixture, worked out by hand in its comment. */
class AttendanceReportsIT extends NovemberFixture {

    private static String code(Person person) {
        return person.employee().getEmployeeCode();
    }

    @Test
    @Tag("REQ-RPT-01")
    void monthlyAttendanceCountsEveryDayKind() throws Exception {
        Report report = fortnight(hr, "monthly-attendance");

        assertThat(report.json().get("type").asString()).isEqualTo("monthly-attendance");
        assertThat(report.json().get("from").asString()).isEqualTo(FROM);
        assertThat(report.json().get("columns").size()).isEqualTo(13);
        assertThat(report.rows()).containsExactly(
                List.of(code(admin), "Adam Admin", "People", "9", "0", "0", "0", "9", "0.00", "0", "0", "0", "0.00"),
                List.of(code(arjun), "Arjun Mehta", "Engineering", "9", "5", "1", "0", "1", "2.00", "1", "1", "0",
                        "52.23"),
                List.of(code(carla), "Carla Mendes", "Sales", "7", "6", "0", "1", "0", "0.00", "1", "1", "0",
                        "57.03"),
                List.of(code(dev), "Dev Rao", "Engineering", "4", "2", "0", "0", "2", "0.00", "0", "0", "0",
                        "18.00"),
                List.of(code(hr), "Hema Rao", "People", "9", "0", "0", "0", "9", "0.00", "0", "0", "0", "0.00"),
                List.of(code(maya), "Maya Iyer", "Engineering", "9", "8", "0", "0", "0", "1.00", "0", "0", "0",
                        "72.00"),
                List.of(code(zoe), "Zoë Ñúñez", "Engineering", "9", "4", "1", "0", "2", "1.50", "2", "1", "1",
                        "39.63"));
        assertThat(report.summary()).containsExactly("Employees=7", "Working days=56", "Present days=25",
                "Absent days=23", "Leave days=4.50", "Late arrivals=4", "Worked hours=238.90");
    }

    @Test
    @Tag("REQ-RPT-01")
    void aMonthCountsOnlyPastDaysAsAbsent() throws Exception {
        Report report = new Report(report(hr, "monthly-attendance", "month", "2026-11", "employeeId",
                String.valueOf(zoe.employeeId())));

        assertThat(report.json().get("to").asString()).isEqualTo("2026-11-30");
        // 20 working days; 16–27 Nov are past and empty (absent), 30 Nov is still to come.
        assertThat(report.rows()).containsExactly(List.of(code(zoe), "Zoë Ñúñez", "Engineering", "20", "4", "1",
                "0", "12", "1.50", "2", "1", "1", "39.63"));
    }

    @Test
    @Tag("REQ-RPT-02")
    void employeeAttendanceListsEveryDate() throws Exception {
        Report report = fortnight(hr, "employee-attendance", "employeeId", String.valueOf(zoe.employeeId()));

        assertThat(report.rows()).containsExactly(
                List.of("2026-11-02", "Mon", "Present", "09:30", "18:30", "9.00", "No", "No", "", ""),
                List.of("2026-11-03", "Tue", "Present", "09:52", "18:40", "8.80", "Yes", "No", "", ""),
                List.of("2026-11-04", "Wed", "Half day", "09:30", "14:00", "4.50", "No", "Yes", "", ""),
                List.of("2026-11-05", "Thu", "Missing check-out", "10:05", "", "", "Yes", "", "", ""),
                List.of("2026-11-06", "Fri", "On leave", "", "", "", "", "", "Casual leave", ""),
                List.of("2026-11-07", "Sat", "Worked on a day off", "10:00", "14:00", "4.00", "No", "No", "", ""),
                List.of("2026-11-08", "Sun", "Weekend", "", "", "", "", "", "", ""),
                List.of("2026-11-09", "Mon", "Absent", "", "", "", "", "", "", ""),
                List.of("2026-11-10", "Tue", "Holiday", "", "", "", "", "", "", "Founders' Day"),
                List.of("2026-11-11", "Wed", "Present", "14:00", "18:30", "4.50", "No", "No",
                        "Casual leave (first half)", ""),
                List.of("2026-11-12", "Thu", "Present", "09:40", "18:30", "8.83", "No", "No", "", ""),
                List.of("2026-11-13", "Fri", "Absent", "", "", "", "", "", "", ""));
        assertThat(report.summary()).containsExactly("Working days=9", "Present=4", "Half days=1", "Short days=0",
                "Absent=2", "Leave days=1.50", "Late arrivals=2", "Early departures=1", "Missing check-outs=1",
                "Worked hours=39.63", "Average hours per day=6.61");
        assertThat(report.json().get("filters").toString()).contains("Zoë Ñúñez (" + code(zoe) + ")");
    }

    @Test
    @Tag("REQ-RPT-02")
    void employeeAttendanceShowsDaysOutsideEmployment() throws Exception {
        Report report = fortnight(hr, "employee-attendance", "employeeId", String.valueOf(carla.employeeId()));

        assertThat(report.column("status").subList(0, 3)).containsExactly("Not employed", "Not employed", "Present");
        assertThat(report.summary()).contains("Working days=7", "Short days=1", "Average hours per day=8.15");
    }

    @Test
    @Tag("REQ-RPT-03")
    void departmentSummaryAggregatesItsMembers() throws Exception {
        Report report = fortnight(hr, "department-summary");

        assertThat(report.rows()).containsExactly(
                List.of("Engineering", "4", "31", "22", "5", "81.5", "4.50", "3"),
                List.of("People", "2", "18", "0", "18", "0.0", "0.00", "0"),
                List.of("Sales", "1", "7", "7", "0", "100.0", "0.00", "1"));
        assertThat(report.summary()).containsExactly("Departments=3", "Employees=7", "Attendance rate (%)=55.8",
                "Leave days=4.50", "Late arrivals=4");
    }

    @Test
    @Tag("REQ-RPT-03")
    void departmentFilterKeepsOneDepartment() throws Exception {
        Report report = fortnight(hr, "department-summary", "departmentId", String.valueOf(sales.getId()));

        assertThat(report.column("department")).containsExactly("Sales");
        assertThat(report.json().get("filters").toString()).contains("\"Department\"", "\"Sales\"");
    }

    @Test
    @Tag("REQ-RPT-06")
    void absenteeismRanksByAbsentDaysThenRate() throws Exception {
        Report report = fortnight(hr, "absenteeism");

        assertThat(report.rows()).containsExactly(
                List.of("1", code(admin), "Adam Admin", "People", "9", "0", "9", "0.00", "100.0"),
                List.of("1", code(hr), "Hema Rao", "People", "9", "0", "9", "0.00", "100.0"),
                List.of("3", code(dev), "Dev Rao", "Engineering", "4", "2", "2", "0.00", "50.0"),
                List.of("4", code(zoe), "Zoë Ñúñez", "Engineering", "9", "6", "2", "1.50", "25.0"),
                List.of("5", code(arjun), "Arjun Mehta", "Engineering", "9", "6", "1", "2.00", "14.3"));
        assertThat(report.summary()).containsExactly("Employees=7", "Employees with absences=5", "Days absent=23",
                "Absence rate (%)=44.2");
    }

    @Test
    @Tag("REQ-RPT-07")
    void lateArrivalsMeasureMinutesFromTheScheduledStart() throws Exception {
        Report report = fortnight(hr, "late-arrivals");

        assertThat(report.rows()).containsExactly(
                List.of("2026-11-03", code(zoe), "Zoë Ñúñez", "Engineering", "09:30", "09:52", "22"),
                List.of("2026-11-05", code(zoe), "Zoë Ñúñez", "Engineering", "09:30", "10:05", "35"),
                List.of("2026-11-06", code(carla), "Carla Mendes", "Sales", "09:30", "09:58", "28"),
                List.of("2026-11-11", code(arjun), "Arjun Mehta", "Engineering", "09:30", "09:46", "16"));
        assertThat(report.summary()).containsExactly("Late arrivals=4", "Employees late=3",
                "Average minutes after start=25.3", "Longest delay (minutes)=35");
    }

    @Test
    @Tag("REQ-RPT-07")
    void aMorningLeaveMovesTheScheduledStartToMidday() throws Exception {
        record(arjun, nov(19), "14:20", "18:30", "PRESENT", true, false);
        leave(arjun, "CL", nov(19), nov(19), "FIRST_HALF", "0.5", "APPROVED");

        Report report = new Report(report(hr, "late-arrivals", "from", "2026-11-19", "to", "2026-11-19"));

        assertThat(report.rows()).containsExactly(
                List.of("2026-11-19", code(arjun), "Arjun Mehta", "Engineering", "14:00", "14:20", "20"));
    }

    @Test
    @Tag("REQ-RPT-07")
    void noLateArrivalsGiveAnEmptyReport() throws Exception {
        Report report = fortnight(hr, "late-arrivals", "departmentId", String.valueOf(people.getId()));

        assertThat(report.rows()).isEmpty();
        assertThat(report.summary()).containsExactly("Late arrivals=0", "Employees late=0",
                "Average minutes after start=–", "Longest delay (minutes)=0");
    }

    @Test
    @Tag("REQ-RPT-08")
    void workingHoursUseExactTotals() throws Exception {
        Report report = fortnight(hr, "working-hours");

        assertThat(report.rows()).containsExactly(
                List.of(code(admin), "Adam Admin", "People", "0", "0.00", "0.00", "0"),
                List.of(code(arjun), "Arjun Mehta", "Engineering", "6", "52.23", "8.71", "1"),
                List.of(code(carla), "Carla Mendes", "Sales", "7", "57.03", "8.15", "1"),
                List.of(code(dev), "Dev Rao", "Engineering", "2", "18.00", "9.00", "0"),
                List.of(code(hr), "Hema Rao", "People", "0", "0.00", "0.00", "0"),
                List.of(code(maya), "Maya Iyer", "Engineering", "8", "72.00", "9.00", "0"),
                List.of(code(zoe), "Zoë Ñúñez", "Engineering", "6", "39.63", "6.61", "1"));
        assertThat(report.summary()).containsExactly("Employees=7", "Days worked=29", "Total hours=238.90",
                "Average hours per day=8.24", "Days below full day=3");
    }

    @Test
    @Tag("REQ-RPT-01")
    @Tag("REQ-RPT-13")
    void reportsMatchTheAttendancePage() throws Exception {
        String month = mvc.perform(get("/api/attendance/employees/" + zoe.employeeId()).param("month", "2026-11")
                        .with(as(hr)))
                .andReturn().getResponse().getContentAsString();
        JsonNode summary = JSON.readTree(month).get("summary");
        Report report = new Report(report(hr, "monthly-attendance", "month", "2026-11", "employeeId",
                String.valueOf(zoe.employeeId())));

        List<String> row = report.rows().getFirst();
        assertThat(row.subList(3, 12)).containsExactly(text(summary.get("workingDays")), text(summary.get("present")),
                text(summary.get("halfDays")), text(summary.get("shortDays")), text(summary.get("absent")),
                summary.get("leaveDays").decimalValue().setScale(2).toPlainString(), text(summary.get("late")),
                text(summary.get("earlyDepartures")), text(summary.get("missingCheckouts")));
    }
}
