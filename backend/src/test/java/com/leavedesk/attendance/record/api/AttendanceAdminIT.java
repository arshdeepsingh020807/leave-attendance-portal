package com.leavedesk.attendance.record.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.attendance.AttendanceIntegrationTest;
import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-ATT-09")
class AttendanceAdminIT extends AttendanceIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 11, 20);

    private Department sales;
    private Person hr;
    private Person manager;
    private Person alice;
    private Person bob;

    @BeforeEach
    void setUp() {
        Department engineering = data.department("ENG", "Engineering");
        sales = data.department("SAL", "Sales");
        hr = person(data.department("HRD", "People"), null, Role.HR);
        manager = person(engineering, null, Role.MANAGER);
        alice = person(engineering, manager);
        bob = person(sales, null);
        at(TODAY, "12:00");
    }

    private ResultActions create(Person actor, String json) throws Exception {
        return mvc.perform(post("/api/attendance").with(as(actor)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions update(Person actor, long id, String json) throws Exception {
        return mvc.perform(put("/api/attendance/" + id).with(as(actor)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String entry(long employeeId, LocalDate date, String in, String out) {
        return """
                {"employeeId":%d,"workDate":"%s","checkIn":"%s","checkOut":"%s","reason":"Biometric reader was down"}"""
                .formatted(employeeId, date, in, out);
    }

    private void seedRegister() {
        record(alice, LocalDate.of(2026, 11, 23), "09:30", "18:30", "PRESENT", false);
        record(alice, LocalDate.of(2026, 11, 24), "09:30", null, null, false);
        record(alice, TODAY, "09:30", null, null, false);
        record(bob, LocalDate.of(2026, 11, 23), "10:00", "14:00", "HALF_DAY", true);
    }

    @Test
    void registerFiltersSortsAndPaginates() throws Exception {
        seedRegister();
        mvc.perform(get("/api/attendance").with(as(hr)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(4)))
                .andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.items[0].workDate").value("2026-11-25"))
                .andExpect(jsonPath("$.items[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.items[1].status").value("MISSING_CHECKOUT"))
                .andExpect(jsonPath("$.items[0].employee.name").value(alice.employee().getFullName()))
                .andExpect(jsonPath("$.items[0].employee.department").value("Engineering"))
                .andExpect(jsonPath("$.items[0].source").value("SELF"));
        expectCount(Map.of("employeeId", String.valueOf(bob.employeeId())), 1);
        expectCount(Map.of("departmentId", sales.getId().toString()), 1);
        expectCount(Map.of("status", "MISSING_CHECKOUT"), 1);
        expectCount(Map.of("status", "IN_PROGRESS"), 1);
        expectCount(Map.of("status", "PRESENT"), 1);
        expectCount(Map.of("late", "true"), 1);
        expectCount(Map.of("from", "2026-11-23", "to", "2026-11-23"), 2);
        expectCount(Map.of("from", "2026-11-24"), 2);
        mvc.perform(get("/api/attendance").param("size", "1").param("page", "1").param("sort", "workDate,asc")
                        .with(as(hr)))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].workDate").value("2026-11-23"))
                .andExpect(jsonPath("$.totalPages").value(4));
        mvc.perform(get("/api/attendance").param("sort", "employee,desc").with(as(hr)))
                .andExpect(jsonPath("$.items[0].employee.id").value(bob.employeeId()));
        mvc.perform(get("/api/attendance").param("sort", "checkIn").with(as(hr)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/attendance").param("status", "ABSENT").with(as(hr)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private void expectCount(Map<String, String> params, int expected) throws Exception {
        var request = get("/api/attendance").with(as(hr));
        params.forEach(request::param);
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(expected));
    }

    @Test
    @Tag("REQ-RBAC-05")
    void registerIsForAttendanceManagersOnly() throws Exception {
        mvc.perform(get("/api/attendance").with(as(alice))).andExpect(status().isForbidden());
        mvc.perform(get("/api/attendance").with(as(manager))).andExpect(status().isForbidden());
        create(manager, entry(alice.employeeId(), FRIDAY, "09:30", "18:30")).andExpect(status().isForbidden());
        update(alice, 1, "{\"checkIn\":\"09:30\",\"checkOut\":\"18:30\",\"reason\":\"Fix my day\",\"version\":0}")
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/attendance")).andExpect(status().isUnauthorized());
        assertThat(records()).isZero();
    }

    @Test
    void registerQueryCountDoesNotGrowWithRows() throws Exception {
        seedRegister();
        long small = statements(() -> mvc.perform(get("/api/attendance").param("size", "2").with(as(hr)))
                .andExpect(jsonPath("$.items", hasSize(2))));
        for (int day = 2; day <= 13; day++) {
            record(day % 2 == 0 ? alice : bob, LocalDate.of(2026, 11, day), "09:30", "18:30", "PRESENT", false);
        }
        long large = statements(() -> mvc.perform(get("/api/attendance").param("size", "10").with(as(hr)))
                .andExpect(jsonPath("$.items", hasSize(10))));
        assertThat(small).isEqualTo(2);
        assertThat(large).isEqualTo(small);
    }

    @Test
    @Tag("REQ-AUD-01")
    void hrAddsAMissingDayWithAuditAndNotification() throws Exception {
        create(hr, entry(alice.employeeId(), FRIDAY, "09:50", "18:30"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workDate").value("2026-11-20"))
                .andExpect(jsonPath("$.checkIn").value("2026-11-20T09:50:00+05:30"))
                .andExpect(jsonPath("$.workedMinutes").value(520))
                .andExpect(jsonPath("$.status").value("PRESENT"))
                .andExpect(jsonPath("$.late").value(true))
                .andExpect(jsonPath("$.source").value("HR"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.employee.id").value(alice.employeeId()));

        assertThat(count("""
                SELECT count(*) FROM audit_log WHERE category = 'ATTENDANCE' AND action = 'ATTENDANCE_CREATED'
                AND before_data IS NULL AND after_data ->> 'reason' = 'Biometric reader was down'
                AND after_data ->> 'checkOut' = '2026-11-20T18:30+05:30' AND actor_id = ?""", hr.userId()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM notification WHERE user_id = ? AND type = 'ATTENDANCE_UPDATED'",
                alice.userId())).isEqualTo(1);

        create(hr, entry(alice.employeeId(), FRIDAY, "10:00", "18:00"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"));
        assertThat(records()).isEqualTo(1);
    }

    @Test
    @Tag("REQ-RBAC-04")
    void hrCannotAddOrEditTheirOwnAttendance() throws Exception {
        create(hr, entry(hr.employeeId(), FRIDAY, "09:30", "18:30"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL"));
        long own = record(hr, FRIDAY, "09:30", null, null, false);
        update(hr, own, "{\"checkIn\":\"09:30\",\"checkOut\":\"18:30\",\"reason\":\"Fix my day\",\"version\":0}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL"));
        assertThat(count("SELECT count(*) FROM attendance_record WHERE check_out_at IS NOT NULL")).isZero();
    }

    @Test
    void createRejectsInvalidEntries() throws Exception {
        create(hr, entry(999999, FRIDAY, "09:30", "18:30")).andExpect(status().isNotFound());
        Person joiner = joiner(sales, TODAY);
        create(hr, entry(joiner.employeeId(), FRIDAY, "09:30", "18:30"))
                .andExpect(status().isUnprocessableContent());
        create(hr, entry(alice.employeeId(), TODAY, "09:30", "18:00"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Attendance times cannot be in the future."));
        create(hr, entry(alice.employeeId(), FRIDAY, "18:30", "09:30"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.checkOutAfterCheckIn").value("Check-out must be later than check-in."));
        create(hr, entry(alice.employeeId(), FRIDAY, "9:30", "18:30")).andExpect(status().isBadRequest());
        create(hr, "{\"employeeId\":" + alice.employeeId() + ",\"workDate\":\"2026-11-20\",\"reason\":\"abc\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.checkIn").value("Enter the check-in time."))
                .andExpect(jsonPath("$.errors.checkOut").value("Enter the check-out time."))
                .andExpect(jsonPath("$.errors.reason").value("The reason must be 5 to 1000 characters."));
        assertThat(records()).isZero();
    }

    @Test
    @Tag("REQ-AUD-01")
    @Tag("REQ-ATT-05")
    void hrFixesAMissingCheckOutWithVersionCheck() throws Exception {
        long id = record(alice, LocalDate.of(2026, 11, 24), "09:30", null, null, false);
        String body = "{\"checkIn\":\"09:40\",\"checkOut\":\"18:30\",\"reason\":\"Forgot to check out\",\"version\":0}";
        update(hr, id, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRESENT"))
                .andExpect(jsonPath("$.checkOut").value("2026-11-24T18:30:00+05:30"))
                .andExpect(jsonPath("$.workedMinutes").value(530))
                .andExpect(jsonPath("$.source").value("HR"))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(count("""
                SELECT count(*) FROM audit_log WHERE action = 'ATTENDANCE_UPDATED' AND entity_id = ?
                AND before_data ->> 'checkIn' = '2026-11-24T09:30+05:30' AND before_data ->> 'checkOut' IS NULL
                AND after_data ->> 'checkIn' = '2026-11-24T09:40+05:30' AND after_data ->> 'source' = 'HR'
                AND after_data ->> 'reason' = 'Forgot to check out'""", String.valueOf(id))).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM notification WHERE user_id = ?", alice.userId())).isEqualTo(1);

        update(hr, id, body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        update(hr, 999999, body).andExpect(status().isNotFound());
        update(hr, id, "{\"checkIn\":\"09:40\",\"checkOut\":\"18:30\",\"reason\":\"Again\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.version").value("The record version is required."));
    }
}
