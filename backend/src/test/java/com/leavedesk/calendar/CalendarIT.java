package com.leavedesk.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneOffset;

import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;

@Tag("REQ-CAL-02")
class CalendarIT extends LeaveIntegrationTest {

    private static final String JUNE = "/api/calendar?month=2026-06";

    @Test
    void myMonthShowsDayKindsHolidaysAttendanceAndMyLeave() throws Exception {
        jdbc.sql("INSERT INTO holiday (holiday_date, name, type) VALUES ('2026-06-16', 'Founders day', "
                + "'ORGANIZATIONAL')").update();
        var checkIn = LocalDate.of(2026, 6, 9).atTime(9, 30).atZone(ZONE).toInstant();
        jdbc.sql("""
                        INSERT INTO attendance_record (employee_id, work_date, check_in_at, check_out_at, worked_minutes,
                                                       status) VALUES (?, '2026-06-09', ?, ?, 540, 'PRESENT')""")
                .params(employee.employeeId(), checkIn.atOffset(ZoneOffset.UTC),
                        checkIn.plusSeconds(540 * 60).atOffset(ZoneOffset.UTC)).update();
        long leave = submitted(employee, "EL", LocalDate.of(2026, 6, 12), LocalDate.of(2026, 6, 17));
        submitted(teammate, "CL", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15));

        mvc.perform(get(JUNE).with(as(employee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-06"))
                .andExpect(jsonPath("$.days", hasSize(30)))
                .andExpect(jsonPath("$.days[8].date").value("2026-06-09"))
                .andExpect(jsonPath("$.days[8].kind").value("WORKING"))
                .andExpect(jsonPath("$.days[8].attendance.status").value("PRESENT"))
                .andExpect(jsonPath("$.days[8].attendance.checkIn").value("2026-06-09T04:00:00Z"))
                .andExpect(jsonPath("$.days[9].attendance").doesNotExist())
                .andExpect(jsonPath("$.days[11].leaves[0].requestId").value(leave))
                .andExpect(jsonPath("$.days[11].leaves[0].status").value("PENDING_MANAGER"))
                .andExpect(jsonPath("$.days[11].leaves[0].leaveType.code").value("EL"))
                .andExpect(jsonPath("$.days[12].kind").value("WEEKEND"))
                .andExpect(jsonPath("$.days[12].leaves").isEmpty())
                .andExpect(jsonPath("$.days[14].leaves", hasSize(1)))
                .andExpect(jsonPath("$.days[15].kind").value("HOLIDAY"))
                .andExpect(jsonPath("$.days[15].holiday.name").value("Founders day"))
                .andExpect(jsonPath("$.days[15].holiday.type").value("ORGANIZATIONAL"))
                .andExpect(jsonPath("$.days[15].leaves").isEmpty())
                .andExpect(jsonPath("$.days[16].leaves[0].employee.id").value(employee.employeeId()));
    }

    @Test
    @Tag("REQ-RBAC-03")
    void managersSeeTheirTeamWithoutAttendance() throws Exception {
        submitted(employee, "CL", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15));
        submitted(teammate, "CL", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15), "SECOND_HALF");
        Person stranger = person(engineering, outsider);
        submitted(stranger, "CL", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15));
        mvc.perform(get(JUNE + "&scope=team").with(as(manager)))
                .andExpect(jsonPath("$.days[14].leaves", hasSize(2)))
                .andExpect(jsonPath("$.days[14].attendance").doesNotExist());
        mvc.perform(get(JUNE + "&scope=team").with(as(employee))).andExpect(status().isForbidden());
        mvc.perform(get(JUNE + "&scope=org").with(as(manager))).andExpect(status().isForbidden());
    }

    @Test
    void hrSeesTheOrganisationOptionallyByDepartment() throws Exception {
        var sales = data.department("SAL", "Sales");
        Person seller = person(sales, manager);
        submitted(employee, "CL", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15));
        submitted(seller, "CL", LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15));
        setToday(LocalDate.of(2026, 5, 20));
        approved(teammate, "CL", LocalDate.of(2026, 5, 29), LocalDate.of(2026, 6, 1));
        setToday(TODAY);
        Statistics statistics = statistics();
        mvc.perform(get(JUNE + "&scope=org").with(as(hr)))
                .andExpect(jsonPath("$.days[14].leaves", hasSize(2)))
                .andExpect(jsonPath("$.days[0].leaves[0].status").value("APPROVED"));
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(3);
        mvc.perform(get(JUNE + "&scope=org&departmentId=" + sales.getId()).with(as(hr)))
                .andExpect(jsonPath("$.days[14].leaves", hasSize(1)))
                .andExpect(jsonPath("$.days[14].leaves[0].employee.name").value(seller.employee().getFullName()));
    }

    @Test
    void invalidParametersAreRejected() throws Exception {
        mvc.perform(get("/api/calendar?month=June").with(as(employee))).andExpect(status().isBadRequest());
        mvc.perform(get(JUNE + "&scope=world").with(as(employee))).andExpect(status().isBadRequest());
        mvc.perform(get(JUNE + "&departmentId=1").with(as(hr))).andExpect(status().isBadRequest());
        mvc.perform(get(JUNE)).andExpect(status().isUnauthorized());
    }
}
