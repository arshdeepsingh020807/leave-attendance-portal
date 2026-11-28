package com.leavedesk.attendance.record.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.attendance.AttendanceIntegrationTest;
import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-ATT-08")
class TeamAttendanceIT extends AttendanceIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    private Department engineering;
    private Person manager;
    private Person present;
    private Person onLeave;
    private Person missing;

    @BeforeEach
    void setUp() {
        engineering = data.department("ENG", "Engineering");
        manager = person(engineering, null, Role.MANAGER);
        present = person(engineering, manager);
        onLeave = person(engineering, manager);
        missing = person(engineering, manager);
        at(TODAY, "11:00");
        record(present, TODAY, "09:50", null, null, true);
        approvedLeave(onLeave, TODAY, TODAY, "FULL_DAY");
    }

    @Test
    void managerSeesDirectReportsOnly() throws Exception {
        Person outsider = person(engineering, null);
        record(outsider, TODAY, "09:00", null, null, false);
        Person inactive = person(engineering, manager);
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(inactive.employeeId()).update();

        mvc.perform(get("/api/attendance/team").with(as(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-11-25"))
                .andExpect(jsonPath("$.members", hasSize(3)))
                .andExpect(jsonPath("$.members[0].employee.id").value(present.employeeId()))
                .andExpect(jsonPath("$.members[0].employee.employeeCode")
                        .value(present.employee().getEmployeeCode()))
                .andExpect(jsonPath("$.members[0].employee.designation").value("Engineer"))
                .andExpect(jsonPath("$.members[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.members[0].checkIn").value("2026-11-25T09:50:00+05:30"))
                .andExpect(jsonPath("$.members[0].late").value(true))
                .andExpect(jsonPath("$.members[1].status").value("ON_LEAVE"))
                .andExpect(jsonPath("$.members[1].leave.type").value("Casual leave"))
                .andExpect(jsonPath("$.members[2].status").value("NOT_CHECKED_IN"))
                .andExpect(jsonPath("$.summary.present").value(1))
                .andExpect(jsonPath("$.summary.onLeave").value(1))
                .andExpect(jsonPath("$.summary.absent").value(0))
                .andExpect(jsonPath("$.summary.notCheckedIn").value(1))
                .andExpect(jsonPath("$.summary.late").value(1));
    }

    @Test
    void pastAndFutureDatesAreDerived() throws Exception {
        mvc.perform(get("/api/attendance/team").param("date", "2026-11-24").with(as(manager)))
                .andExpect(jsonPath("$.members[2].status").value("ABSENT"))
                .andExpect(jsonPath("$.summary.absent").value(3));
        mvc.perform(get("/api/attendance/team").param("date", "2026-11-26").with(as(manager)))
                .andExpect(jsonPath("$.members[0].status").value("UPCOMING"))
                .andExpect(jsonPath("$.summary.notCheckedIn").value(0));
        mvc.perform(get("/api/attendance/team").param("date", "26-11-2026").with(as(manager)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Tag("REQ-RBAC-03")
    @Tag("REQ-RBAC-05")
    void departmentViewNeedsAttendanceManage() throws Exception {
        Department sales = data.department("SAL", "Sales");
        Person seller = person(sales, null);
        Person hr = person(data.department("HRD", "People"), null, Role.HR);

        mvc.perform(get("/api/attendance/team").param("departmentId", sales.getId().toString()).with(as(manager)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/attendance/team").param("departmentId", sales.getId().toString()).with(as(hr)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members", hasSize(1)))
                .andExpect(jsonPath("$.members[0].employee.id").value(seller.employeeId()));
        mvc.perform(get("/api/attendance/team").with(as(hr))).andExpect(jsonPath("$.members", hasSize(0)));
        mvc.perform(get("/api/attendance/team").with(as(present))).andExpect(status().isForbidden());
        mvc.perform(get("/api/attendance/team")).andExpect(status().isUnauthorized());
    }

    @Test
    void queryCountDoesNotGrowWithTheTeam() throws Exception {
        long small = statements(() -> mvc.perform(get("/api/attendance/team").with(as(manager)))
                .andExpect(status().isOk()));
        for (int i = 0; i < 5; i++) {
            Person extra = person(engineering, manager);
            record(extra, TODAY, "09:30", null, null, false);
            approvedLeave(extra, TODAY.plusDays(1), TODAY.plusDays(1), "FULL_DAY");
        }
        long large = statements(() -> mvc.perform(get("/api/attendance/team").with(as(manager)))
                .andExpect(jsonPath("$.members", hasSize(8))));
        assertThat(small).isEqualTo(4);
        assertThat(large).isEqualTo(small);
    }
}
