package com.leavedesk.dashboard;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;

import com.leavedesk.report.ReportIntegrationTest;
import com.leavedesk.support.TestData.Person;

import tools.jackson.databind.JsonNode;

/** Shared helpers for the dashboard tests. Today is Wednesday 25 November 2026, 11:00 in India. */
abstract class DashboardTest extends ReportIntegrationTest {

    protected static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    protected static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    protected static LocalDate dec(int day) {
        return LocalDate.of(2026, 12, day);
    }

    protected JsonNode dashboard(Person viewer, String role) throws Exception {
        return JSON.readTree(mvc.perform(get("/api/dashboard/" + role).with(as(viewer)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    protected void submittedAt(long requestId, Instant at) {
        jdbc.sql("UPDATE leave_request SET submitted_at = ? WHERE id = ?").params(utc(at), requestId).update();
    }

    protected void correction(Person person, LocalDate date, String status) {
        jdbc.sql("""
                        INSERT INTO attendance_correction (employee_id, work_date, requested_check_in,
                                                           requested_check_out, reason, status)
                        VALUES (?, ?, ?, ?, 'Forgot to check out', ?)""")
                .params(person.employeeId(), date, utc(ist(date, "09:30")), utc(ist(date, "18:30")), status)
                .update();
    }
}
