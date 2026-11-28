package com.leavedesk.attendance.record.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.leavedesk.attendance.AttendanceIntegrationTest;
import com.leavedesk.attendance.record.domain.DayStatus;
import com.leavedesk.attendance.record.repo.AttendanceEmployeeRepository;
import com.leavedesk.attendance.record.service.AttendanceHistoryService;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceHistory;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.security.Permission;
import com.leavedesk.department.Department;
import com.leavedesk.employee.Employee;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-ATT-04")
class AttendanceHistoryIT extends AttendanceIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    @Autowired
    private AttendanceHistoryService history;

    @Autowired
    private AttendanceEmployeeRepository employees;

    private Department engineering;
    private Person manager;
    private Person employee;

    @BeforeEach
    void setUp() {
        engineering = data.department("ENG", "Engineering");
        manager = person(engineering, null, Role.MANAGER);
        employee = person(engineering, manager);
        at(TODAY, "12:00");
    }

    private void buildNovember() {
        record(employee, LocalDate.of(2026, 11, 2), "09:30", "18:30", "PRESENT", false);
        long halfDay = record(employee, LocalDate.of(2026, 11, 3), "10:00", "14:00", "HALF_DAY", true);
        jdbc.sql("UPDATE attendance_record SET early_departure = TRUE WHERE id = ?").param(halfDay).update();
        record(employee, LocalDate.of(2026, 11, 4), "09:30", null, null, false);
        holiday(LocalDate.of(2026, 11, 5), "Founders' Day");
        approvedLeave(employee, LocalDate.of(2026, 11, 6), LocalDate.of(2026, 11, 6), "FULL_DAY");
        record(employee, LocalDate.of(2026, 11, 8), "10:00", "13:00", "WORKED_HOLIDAY", false);
        approvedLeave(employee, LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 9), "FIRST_HALF");
        approvedLeave(employee, LocalDate.of(2026, 11, 27), LocalDate.of(2026, 11, 27), "FULL_DAY");
        leave(employee, LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 30), "FULL_DAY", "PENDING_HR");
    }

    @Test
    @Tag("REQ-ATT-05")
    void monthDerivesEveryDayWithoutWritingRecords() throws Exception {
        buildNovember();
        int before = records();
        mvc.perform(get("/api/attendance/me").param("month", "2026-11").with(as(employee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-11"))
                .andExpect(jsonPath("$.employee.id").value(employee.employeeId()))
                .andExpect(jsonPath("$.employee.name").value(employee.employee().getFullName()))
                .andExpect(jsonPath("$.days", hasSize(30)))
                .andExpect(jsonPath("$.days[0].status").value("WEEKEND"))
                .andExpect(jsonPath("$.days[1].status").value("PRESENT"))
                .andExpect(jsonPath("$.days[1].checkIn").value("2026-11-02T09:30:00+05:30"))
                .andExpect(jsonPath("$.days[1].workedMinutes").value(540))
                .andExpect(jsonPath("$.days[2].status").value("HALF_DAY"))
                .andExpect(jsonPath("$.days[2].late").value(true))
                .andExpect(jsonPath("$.days[3].status").value("MISSING_CHECKOUT"))
                .andExpect(jsonPath("$.days[3].checkOut").value(nullValue()))
                .andExpect(jsonPath("$.days[4].status").value("HOLIDAY"))
                .andExpect(jsonPath("$.days[4].kind").value("HOLIDAY"))
                .andExpect(jsonPath("$.days[4].holiday").value("Founders' Day"))
                .andExpect(jsonPath("$.days[5].status").value("ON_LEAVE"))
                .andExpect(jsonPath("$.days[5].leave.type").value("Casual leave"))
                .andExpect(jsonPath("$.days[5].leave.session").value("FULL_DAY"))
                .andExpect(jsonPath("$.days[6].status").value("WEEKEND"))
                .andExpect(jsonPath("$.days[7].status").value("WORKED_HOLIDAY"))
                .andExpect(jsonPath("$.days[8].status").value("HALF_DAY_LEAVE"))
                .andExpect(jsonPath("$.days[8].leave.session").value("FIRST_HALF"))
                .andExpect(jsonPath("$.days[9].status").value("ABSENT"))
                .andExpect(jsonPath("$.days[24].status").value("NOT_CHECKED_IN"))
                .andExpect(jsonPath("$.days[25].status").value("UPCOMING"))
                .andExpect(jsonPath("$.days[26].status").value("ON_LEAVE"))
                .andExpect(jsonPath("$.days[29].status").value("UPCOMING"))
                .andExpect(jsonPath("$.days[29].leave").value(nullValue()))
                .andExpect(jsonPath("$.summary.workingDays").value(20))
                .andExpect(jsonPath("$.summary.present").value(1))
                .andExpect(jsonPath("$.summary.halfDays").value(1))
                .andExpect(jsonPath("$.summary.workedHolidays").value(1))
                .andExpect(jsonPath("$.summary.absent").value(11))
                .andExpect(jsonPath("$.summary.leaveDays").value(2.5))
                .andExpect(jsonPath("$.summary.late").value(1))
                .andExpect(jsonPath("$.summary.earlyDepartures").value(1))
                .andExpect(jsonPath("$.summary.missingCheckouts").value(1))
                .andExpect(jsonPath("$.summary.workedMinutes").value(960))
                .andExpect(jsonPath("$.summary.averageMinutesPerDay").value(320));
        assertThat(records()).isEqualTo(before);
    }

    @Test
    void daysBeforeJoiningAreNotJoined() throws Exception {
        Person joiner = joiner(engineering, LocalDate.of(2026, 11, 16));
        mvc.perform(get("/api/attendance/me").param("month", "2026-11").with(as(joiner)))
                .andExpect(jsonPath("$.days[13].status").value("NOT_JOINED"))
                .andExpect(jsonPath("$.days[14].status").value("NOT_JOINED"))
                .andExpect(jsonPath("$.days[15].status").value("ABSENT"))
                .andExpect(jsonPath("$.summary.workingDays").value(11))
                .andExpect(jsonPath("$.summary.absent").value(7));
    }

    @Test
    void monthDefaultsToTheCurrentOneAndRejectsBadInput() throws Exception {
        mvc.perform(get("/api/attendance/me").with(as(employee)))
                .andExpect(jsonPath("$.month").value("2026-11"));
        mvc.perform(get("/api/attendance/me").param("month", "2026-13").with(as(employee)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(get("/api/attendance/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/attendance/me").with(as(withOnly(employee, Permission.REPORT_ORG))))
                .andExpect(status().isForbidden());
    }

    @Test
    @Tag("REQ-RBAC-02")
    @Tag("REQ-RBAC-03")
    void othersMonthsFollowTheAccessPolicy() throws Exception {
        Person colleague = person(engineering, null);
        Person otherManager = person(engineering, null, Role.MANAGER);
        Person hr = person(data.department("HRD", "People"), null, Role.HR);
        String path = "/api/attendance/employees/" + employee.employeeId();

        mvc.perform(get(path).param("month", "2026-11").with(as(colleague)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(path).param("month", "2026-11").with(as(otherManager))).andExpect(status().isForbidden());
        mvc.perform(get(path).param("month", "2026-11").with(as(manager)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.employee.id").value(employee.employeeId()));
        mvc.perform(get(path).with(as(hr))).andExpect(status().isOk()).andExpect(jsonPath("$.month").value("2026-11"));
        mvc.perform(get(path).with(as(employee))).andExpect(status().isOk());
        mvc.perform(get("/api/attendance/employees/999999").with(as(hr))).andExpect(status().isNotFound());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("REQ-RPT-02")
    void rangeServesManyEmployeesInThreeQueries() throws Exception {
        buildNovember();
        Person second = person(engineering, manager);
        record(second, LocalDate.of(2026, 11, 2), "09:00", "18:00", "PRESENT", false);
        List<Employee> people = List.of(employees.findWithSchedule(employee.employeeId()).orElseThrow(),
                employees.findWithSchedule(second.employeeId()).orElseThrow());
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 10);

        List<AttendanceHistory> result = new ArrayList<>();
        long statements = statements(() -> result.addAll(history.range(people, from, to)));

        assertThat(statements).isEqualTo(3);
        assertThat(result).extracting(h -> h.employee().id()).containsExactly(employee.employeeId(),
                second.employeeId());
        assertThat(result.get(0).days()).hasSize(10);
        assertThat(result.get(1).days().get(1).status()).isEqualTo(DayStatus.PRESENT);
        assertThat(result.get(1).days().get(2).status()).isEqualTo(DayStatus.ABSENT);
        assertThat(result.get(0).summary().missingCheckouts()).isEqualTo(1);
        assertThat(history.range(employee.employeeId(), from, from).days()).hasSize(1);
        assertThat(history.range(List.of(), from, to)).isEmpty();
    }

    @Test
    void rangesMustBeOrderedAndBounded() {
        LocalDate from = LocalDate.of(2026, 1, 1);
        assertThatThrownBy(() -> history.range(employee.employeeId(), from, from.minusDays(1)))
                .isInstanceOf(ApiException.class).hasMessage("The start date must be on or before the end date.");
        assertThatThrownBy(() -> history.range(employee.employeeId(), from, from.plusDays(366)))
                .isInstanceOf(ApiException.class).hasMessage("A date range can cover at most 366 days.");
        assertThat(history.range(employee.employeeId(), from, from.plusDays(365)).days()).hasSize(366);
    }
}
