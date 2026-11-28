package com.leavedesk.attendance.record.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.attendance.AttendanceIntegrationTest;
import com.leavedesk.common.security.Permission;
import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;

class AttendanceSelfServiceIT extends AttendanceIntegrationTest {

    /** Monday. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    private Department engineering;
    private Person employee;

    @BeforeEach
    void setUp() {
        engineering = data.department("ENG", "Engineering");
        employee = person(engineering, null);
    }

    private ResultActions checkIn(Person person) throws Exception {
        return mvc.perform(post("/api/attendance/check-in").with(as(person)).with(csrf()));
    }

    private ResultActions checkOut(Person person) throws Exception {
        return mvc.perform(post("/api/attendance/check-out").with(as(person)).with(csrf()));
    }

    private ResultActions today(Person person) throws Exception {
        return mvc.perform(get("/api/attendance/me/today").with(as(person)));
    }

    @Test
    @Tag("REQ-ATT-01")
    void checkInUsesTheServerClockAndIgnoresClientTimes() throws Exception {
        at(MONDAY, "09:40");
        mvc.perform(post("/api/attendance/check-in").with(as(employee)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"checkIn\":\"2020-01-01T08:00:00Z\",\"workDate\":\"2020-01-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workDate").value("2026-11-23"))
                .andExpect(jsonPath("$.checkIn").value("2026-11-23T09:40:00+05:30"))
                .andExpect(jsonPath("$.checkOut").value(nullValue()))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.late").value(false))
                .andExpect(jsonPath("$.source").value("SELF"));
        assertThat(jdbc.sql("SELECT check_in_at FROM attendance_record").query(OffsetDateTime.class).single()
                .toInstant()).isEqualTo(ist(MONDAY, "09:40"));
    }

    @Test
    @Tag("REQ-ATT-03")
    void checkInAfterGraceIsLate() throws Exception {
        at(MONDAY, "09:46");
        checkIn(employee).andExpect(status().isOk()).andExpect(jsonPath("$.late").value(true));
    }

    @Test
    @Tag("REQ-ATT-02")
    void duplicateCheckInIsRejected() throws Exception {
        at(MONDAY, "09:30");
        checkIn(employee).andExpect(status().isOk());
        clock.set(ist(MONDAY, "11:00"));
        checkIn(employee).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_CHECKED_IN"));
        assertThat(records()).isEqualTo(1);
    }

    @Test
    @Tag("REQ-ATT-02")
    void checkOutNeedsTodaysOpenRecord() throws Exception {
        at(MONDAY, "18:00");
        checkOut(employee).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_CHECKED_IN"));

        at(MONDAY, "09:30");
        checkIn(employee);
        at(MONDAY, "18:30");
        checkOut(employee).andExpect(status().isOk());
        at(MONDAY, "18:45");
        checkOut(employee).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_CHECKED_OUT"));
    }

    @Test
    @Tag("REQ-ATT-03")
    void checkOutComputesWorkedMinutesAndStatus() throws Exception {
        at(MONDAY, "09:30");
        checkIn(employee);
        at(MONDAY, "18:30");
        checkOut(employee).andExpect(status().isOk())
                .andExpect(jsonPath("$.checkOut").value("2026-11-23T18:30:00+05:30"))
                .andExpect(jsonPath("$.workedMinutes").value(540))
                .andExpect(jsonPath("$.status").value("PRESENT"))
                .andExpect(jsonPath("$.late").value(false))
                .andExpect(jsonPath("$.earlyDeparture").value(false))
                .andExpect(jsonPath("$.version").value(1));

        Person other = person(engineering, null);
        at(MONDAY, "10:00");
        checkIn(other);
        at(MONDAY, "14:00");
        checkOut(other).andExpect(jsonPath("$.status").value("HALF_DAY"))
                .andExpect(jsonPath("$.late").value(true))
                .andExpect(jsonPath("$.earlyDeparture").value(true));
    }

    @Test
    void checkOutAtTheSameInstantAsCheckInIsRejected() throws Exception {
        at(MONDAY, "09:30");
        checkIn(employee);
        checkOut(employee).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Check-out must be later than check-in."));
    }

    @Test
    @Tag("REQ-ATT-06")
    void workDateFollowsTheOrganisationZoneAroundMidnight() throws Exception {
        clock.set(Instant.parse("2026-11-23T18:29:00Z")); // 23:59 in India
        checkIn(employee).andExpect(jsonPath("$.workDate").value("2026-11-23"));
        clock.set(Instant.parse("2026-11-23T18:31:00Z")); // 00:01 the next day in India
        checkIn(employee).andExpect(status().isOk()).andExpect(jsonPath("$.workDate").value("2026-11-24"));
        // The previous day stays open (no overnight shifts): it shows as a missing check-out.
        clock.set(Instant.parse("2026-11-24T04:00:00Z"));
        mvc.perform(get("/api/attendance/me").param("month", "2026-11").with(as(employee)))
                .andExpect(jsonPath("$.days[22].status").value("MISSING_CHECKOUT"))
                .andExpect(jsonPath("$.days[23].status").value("IN_PROGRESS"));
    }

    @Test
    @Tag("REQ-ATT-06")
    void anotherZoneIsFollowedAcrossItsDaylightSavingChange() throws Exception {
        jdbc.sql("UPDATE org_setting SET timezone = 'America/New_York'").update();
        orgTime.refresh();
        Person second = person(engineering, null);

        // New York leaves daylight saving time at 02:00 on Sunday 1 November 2026.
        clock.set(Instant.parse("2026-11-01T03:59:00Z")); // 23:59 EDT, Saturday
        checkIn(employee).andExpect(jsonPath("$.workDate").value("2026-10-31"))
                .andExpect(jsonPath("$.checkIn").value("2026-10-31T23:59:00-04:00"));
        clock.set(Instant.parse("2026-11-01T04:01:00Z")); // 00:01 EDT, Sunday
        checkIn(second).andExpect(jsonPath("$.workDate").value("2026-11-01"));
        clock.set(Instant.parse("2026-11-01T07:30:00Z")); // 02:30 EST, after the clocks went back
        checkOut(second).andExpect(jsonPath("$.workedMinutes").value(209))
                .andExpect(jsonPath("$.checkOut").value("2026-11-01T02:30:00-05:00"))
                .andExpect(jsonPath("$.status").value("WORKED_HOLIDAY"));

        clock.set(Instant.parse("2026-11-02T14:45:00Z")); // 09:45 EST, Monday
        checkIn(employee).andExpect(jsonPath("$.late").value(false));
        clock.set(Instant.parse("2026-11-02T14:46:00Z"));
        checkIn(second).andExpect(jsonPath("$.late").value(true));
    }

    @Test
    @Tag("REQ-ATT-03")
    void approvedFullDayLeaveBlocksCheckInButPendingLeaveDoesNot() throws Exception {
        approvedLeave(employee, MONDAY, MONDAY.plusDays(1), "FULL_DAY");
        at(MONDAY, "09:30");
        checkIn(employee).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE"));
        today(employee).andExpect(jsonPath("$.canCheckIn").value(false))
                .andExpect(jsonPath("$.leave.type").value("Casual leave"))
                .andExpect(jsonPath("$.leave.session").value("FULL_DAY"));

        Person other = person(engineering, null);
        leave(other, MONDAY, MONDAY, "FULL_DAY", "PENDING_MANAGER");
        checkIn(other).andExpect(status().isOk());
        assertThat(records()).isEqualTo(1);
    }

    @Test
    @Tag("REQ-ATT-03")
    void morningLeaveMovesTheExpectedStartAndHalvesTheThresholds() throws Exception {
        approvedLeave(employee, MONDAY, MONDAY, "FIRST_HALF");
        at(MONDAY, "14:10");
        checkIn(employee).andExpect(status().isOk()).andExpect(jsonPath("$.late").value(false));
        at(MONDAY, "18:30");
        checkOut(employee).andExpect(jsonPath("$.workedMinutes").value(260))
                .andExpect(jsonPath("$.status").value("PRESENT"))
                .andExpect(jsonPath("$.earlyDeparture").value(false));
    }

    @Test
    @Tag("REQ-ATT-03")
    void afternoonLeaveEndsTheExpectedDayAtTheMidpoint() throws Exception {
        approvedLeave(employee, MONDAY, MONDAY, "SECOND_HALF");
        at(MONDAY, "09:50");
        checkIn(employee).andExpect(jsonPath("$.late").value(true));
        at(MONDAY, "12:00");
        checkOut(employee).andExpect(jsonPath("$.earlyDeparture").value(true))
                .andExpect(jsonPath("$.workedMinutes").value(130))
                .andExpect(jsonPath("$.status").value("HALF_DAY"));
    }

    @Test
    @Tag("REQ-ATT-11")
    void weekendAndHolidayWorkIsAWorkedHoliday() throws Exception {
        LocalDate saturday = MONDAY.minusDays(2);
        at(saturday, "11:00");
        checkIn(employee).andExpect(jsonPath("$.late").value(false));
        at(saturday, "13:00");
        checkOut(employee).andExpect(jsonPath("$.status").value("WORKED_HOLIDAY"))
                .andExpect(jsonPath("$.earlyDeparture").value(false));

        holiday(MONDAY, "Guru Nanak Jayanti");
        at(MONDAY, "12:00");
        today(employee).andExpect(jsonPath("$.dayKind").value("HOLIDAY"))
                .andExpect(jsonPath("$.holiday.name").value("Guru Nanak Jayanti"))
                .andExpect(jsonPath("$.canCheckIn").value(true));
        checkIn(employee).andExpect(jsonPath("$.late").value(false));
        at(MONDAY, "20:00");
        checkOut(employee).andExpect(jsonPath("$.status").value("WORKED_HOLIDAY"))
                .andExpect(jsonPath("$.workedMinutes").value(480));
    }

    @Test
    void checkInIsRefusedBeforeJoiningOrWhenInactive() throws Exception {
        Person newcomer = joiner(engineering, MONDAY.plusDays(7));
        at(MONDAY, "09:30");
        checkIn(newcomer).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("You can check in from your joining date, 2026-11-30."));
        today(newcomer).andExpect(jsonPath("$.canCheckIn").value(false));

        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(employee.employeeId()).update();
        checkIn(employee).andExpect(status().isUnprocessableContent());
        today(employee).andExpect(jsonPath("$.canCheckIn").value(false));
        assertThat(records()).isZero();
    }

    @Test
    @Tag("REQ-ATT-01")
    void todayShowsScheduleRecordAndAllowedActions() throws Exception {
        at(MONDAY, "08:55");
        today(employee).andExpect(status().isOk())
                .andExpect(jsonPath("$.workDate").value("2026-11-23"))
                .andExpect(jsonPath("$.dayKind").value("WORKING"))
                .andExpect(jsonPath("$.holiday").value(nullValue()))
                .andExpect(jsonPath("$.leave").value(nullValue()))
                .andExpect(jsonPath("$.record").value(nullValue()))
                .andExpect(jsonPath("$.schedule.startTime").value("09:30"))
                .andExpect(jsonPath("$.schedule.endTime").value("18:30"))
                .andExpect(jsonPath("$.schedule.graceMinutes").value(15))
                .andExpect(jsonPath("$.canCheckIn").value(true))
                .andExpect(jsonPath("$.canCheckOut").value(false))
                .andExpect(jsonPath("$.serverTime").value("2026-11-23T08:55:00+05:30"));
        checkIn(employee);
        today(employee).andExpect(jsonPath("$.record.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.record.checkIn").value("2026-11-23T08:55:00+05:30"))
                .andExpect(jsonPath("$.canCheckIn").value(false))
                .andExpect(jsonPath("$.canCheckOut").value(true));
        at(MONDAY, "18:40");
        checkOut(employee);
        today(employee).andExpect(jsonPath("$.record.status").value("PRESENT"))
                .andExpect(jsonPath("$.record.workedMinutes").value(585))
                .andExpect(jsonPath("$.canCheckIn").value(false))
                .andExpect(jsonPath("$.canCheckOut").value(false));
    }

    @Test
    @Tag("REQ-RBAC-05")
    void selfServiceNeedsSignInCsrfAndTheSelfServicePermission() throws Exception {
        at(MONDAY, "09:30");
        mvc.perform(post("/api/attendance/check-in").with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/attendance/me/today")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/attendance/check-in").with(as(employee))).andExpect(status().isForbidden());
        var noSelfService = withOnly(employee, Permission.USER_MANAGE);
        mvc.perform(post("/api/attendance/check-in").with(as(noSelfService)).with(csrf()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(post("/api/attendance/check-out").with(as(noSelfService)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/attendance/me/today").with(as(noSelfService))).andExpect(status().isForbidden());
        assertThat(records()).isZero();
    }

    @Test
    @Tag("REQ-ATT-10")
    void parallelCheckInsStoreExactlyOneRecord() throws Exception {
        at(MONDAY, "09:30");
        List<Integer> statuses = inParallel(10, () -> checkIn(employee).andReturn().getResponse().getStatus());
        assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
        assertThat(statuses).filteredOn(code -> code == 409).hasSize(9);
        assertThat(records()).isEqualTo(1);
    }

    @Test
    @Tag("REQ-ATT-10")
    void parallelCheckOutsCloseTheDayOnce() throws Exception {
        at(MONDAY, "09:30");
        checkIn(employee);
        at(MONDAY, "18:30");
        List<Integer> statuses = inParallel(10, () -> checkOut(employee).andReturn().getResponse().getStatus());
        assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
        assertThat(statuses).filteredOn(code -> code == 409).hasSize(9);
        assertThat(count("SELECT version FROM attendance_record")).isEqualTo(1);
    }
}
