package com.leavedesk.attendance.correction.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.attendance.AttendanceIntegrationTest;
import com.leavedesk.department.Department;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import tools.jackson.databind.json.JsonMapper;

@Tag("REQ-ATT-07")
class CorrectionIT extends AttendanceIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Department engineering;
    private Person hr;
    private Person secondHr;
    private Person manager;
    private Person alice;

    @BeforeEach
    void setUp() {
        engineering = data.department("ENG", "Engineering");
        Department people = data.department("HRD", "People");
        hr = person(people, null, Role.HR);
        secondHr = person(people, null, Role.HR);
        manager = person(engineering, null, Role.MANAGER);
        alice = person(engineering, manager);
        at(TODAY, "12:00");
    }

    private ResultActions submit(Person person, LocalDate date, String in, String out, String reason)
            throws Exception {
        return mvc.perform(post("/api/attendance-corrections").with(as(person)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"workDate\":\"%s\",\"checkIn\":\"%s\",\"checkOut\":\"%s\",\"reason\":\"%s\"}"
                        .formatted(date, in, out, reason)));
    }

    private long submitted(Person person, LocalDate date) throws Exception {
        String body = submit(person, date, "09:30", "18:30", "Forgot to check out")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).get("id").asLong();
    }

    private ResultActions review(Person reviewer, long id, String action, String body) throws Exception {
        return mvc.perform(post("/api/attendance-corrections/" + id + "/" + action).with(as(reviewer)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int notifications(String type) {
        return count("SELECT count(*) FROM notification WHERE type = ?", type);
    }

    @Test
    @Tag("REQ-WF-07")
    @Tag("REQ-NOT-02")
    void submissionNotifiesEveryOtherAttendanceManagerOnce() throws Exception {
        submit(alice, YESTERDAY, "09:30", "18:30", "  Forgot to check out  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.workDate").value("2026-11-24"))
                .andExpect(jsonPath("$.checkIn").value("09:30"))
                .andExpect(jsonPath("$.checkOut").value("18:30"))
                .andExpect(jsonPath("$.reason").value("Forgot to check out"))
                .andExpect(jsonPath("$.employee.department").value("Engineering"))
                .andExpect(jsonPath("$.version").value(0));
        assertThat(jdbc.sql("SELECT user_id FROM notification WHERE type = 'CORRECTION_SUBMITTED' ORDER BY user_id")
                .query(Long.class).list()).containsExactly(hr.userId(), secondHr.userId());
        assertThat(jdbc.sql("SELECT body FROM notification LIMIT 1").query(String.class).single())
                .contains("24 Nov 2026").contains("09:30–18:30");

        long own = submitted(hr, YESTERDAY);
        assertThat(jdbc.sql("SELECT user_id FROM notification WHERE dedupe_key LIKE ?")
                .param("correction:" + own + ":%").query(Long.class).list()).containsExactly(secondHr.userId());
        assertThat(records()).isZero();
    }

    @Test
    void submissionRules() throws Exception {
        submit(alice, TODAY, "09:30", "18:30", "Forgot to check out").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("Corrections are only for past days. Use check-in and check-out for today."));
        submit(alice, TODAY.plusDays(1), "09:30", "18:30", "Forgot").andExpect(status().isUnprocessableContent());
        submit(alice, TODAY.minusDays(31), "09:30", "18:30", "Forgot").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Corrections can only be requested for the last 30 days."));
        submit(alice, TODAY.minusDays(30), "09:30", "18:30", "Forgot").andExpect(status().isCreated());
        jdbc.sql("UPDATE org_setting SET correction_window_days = 5").update();
        submit(alice, TODAY.minusDays(6), "09:30", "18:30", "Forgot").andExpect(status().isUnprocessableContent());

        Person joiner = joiner(engineering, YESTERDAY);
        submit(joiner, YESTERDAY.minusDays(1), "09:30", "18:30", "Forgot").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("The date is before your joining date."));

        submit(alice, YESTERDAY, "09:30", "18:30", "abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.reason").value("The reason must be 5 to 1000 characters."));
        submit(alice, YESTERDAY, "18:30", "18:30", "Forgot").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.checkOutAfterCheckIn").exists());
        submit(alice, YESTERDAY, "9:30", "18:30", "Forgot").andExpect(status().isBadRequest());
        mvc.perform(post("/api/attendance-corrections").with(as(alice)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Forgot it\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.workDate").value("Enter the date to correct."));
        mvc.perform(post("/api/attendance-corrections").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    @Test
    void onePendingCorrectionPerDate() throws Exception {
        long first = submitted(alice, YESTERDAY);
        submit(alice, YESTERDAY, "10:00", "18:00", "Second try").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"))
                .andExpect(jsonPath("$.detail").value("A correction for this date is already awaiting review."));
        mvc.perform(post("/api/attendance-corrections/" + first + "/cancel").with(as(alice)).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        submit(alice, YESTERDAY, "10:00", "18:00", "Second try").andExpect(status().isCreated());
    }

    @Test
    @Tag("REQ-RBAC-04")
    @Tag("REQ-RBAC-05")
    void queueShowsOtherPeoplesRequestsToAttendanceManagersOnly() throws Exception {
        long alices = submitted(alice, YESTERDAY);
        long hrs = submitted(hr, YESTERDAY);

        mvc.perform(get("/api/attendance-corrections/queue").with(as(hr)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(alices));
        mvc.perform(get("/api/attendance-corrections/queue").with(as(secondHr)))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].id").value(alices))
                .andExpect(jsonPath("$.items[1].id").value(hrs));
        mvc.perform(get("/api/attendance-corrections/queue").param("status", "APPROVED").with(as(secondHr)))
                .andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/attendance-corrections/queue").with(as(manager))).andExpect(status().isForbidden());
        mvc.perform(get("/api/attendance-corrections/queue").with(as(alice))).andExpect(status().isForbidden());

        mvc.perform(get("/api/attendance-corrections/mine").with(as(alice)))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(alices));
        review(manager, alices, "approve", "{\"version\":0}").andExpect(status().isForbidden());
        review(alice, alices, "approve", "{\"version\":0}").andExpect(status().isForbidden());
    }

    @Test
    @Tag("REQ-AUD-01")
    @Tag("REQ-WF-07")
    void approvalCreatesTheMissingRecord() throws Exception {
        LocalDate friday = LocalDate.of(2026, 11, 20);
        long id = submitted(alice, friday);
        review(hr, id, "approve", "{\"remarks\":\"  \",\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewRemarks").doesNotExist())
                .andExpect(jsonPath("$.reviewedAt").value("2026-11-25T12:00:00+05:30"))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(count("""
                SELECT count(*) FROM attendance_record WHERE employee_id = ? AND work_date = ? AND source = 'CORRECTION'
                AND status = 'PRESENT' AND worked_minutes = 540 AND NOT late AND NOT early_departure""",
                alice.employeeId(), friday)).isEqualTo(1);
        assertThat(count("""
                SELECT count(*) FROM audit_log WHERE category = 'ATTENDANCE' AND action = 'CORRECTION_APPROVED'
                AND before_data IS NULL AND after_data ->> 'correctionId' = ? AND actor_id = ?""",
                String.valueOf(id), hr.userId())).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM notification WHERE type = 'CORRECTION_REVIEWED' AND user_id = ?",
                alice.userId())).isEqualTo(1);
        mvc.perform(get("/api/attendance/me").param("month", "2026-11").with(as(alice)))
                .andExpect(jsonPath("$.days[19].status").value("PRESENT"));
    }

    @Test
    @Tag("REQ-AUD-01")
    @Tag("REQ-ATT-05")
    void approvalUpdatesAnExistingRecord() throws Exception {
        long recordId = record(alice, YESTERDAY, "10:15", null, null, true);
        long id = submitted(alice, YESTERDAY);
        review(hr, id, "approve", "{\"remarks\":\"Confirmed by the gate log\",\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewRemarks").value("Confirmed by the gate log"));
        assertThat(count("SELECT count(*) FROM attendance_record")).isEqualTo(1);
        assertThat(count("""
                SELECT count(*) FROM attendance_record WHERE id = ? AND source = 'CORRECTION' AND NOT late
                AND check_out_at IS NOT NULL AND status = 'PRESENT'""", recordId)).isEqualTo(1);
        assertThat(count("""
                SELECT count(*) FROM audit_log WHERE action = 'CORRECTION_APPROVED' AND entity_id = ?
                AND before_data ->> 'checkIn' = '2026-11-24T10:15+05:30' AND before_data ->> 'checkOut' IS NULL
                AND (before_data ->> 'late')::boolean AND after_data ->> 'checkOut' = '2026-11-24T18:30+05:30'""",
                String.valueOf(recordId))).isEqualTo(1);
        assertThat(jdbc.sql("SELECT body FROM notification WHERE type = 'CORRECTION_REVIEWED'").query(String.class)
                .single()).isEqualTo("Your correction for 24 Nov 2026 was approved. Remarks: Confirmed by the gate log");
    }

    @Test
    @Tag("REQ-RBAC-04")
    void reviewersCannotApproveTheirOwnAndOnlyPendingCurrentVersionsChange() throws Exception {
        long own = submitted(hr, YESTERDAY);
        review(hr, own, "approve", "{\"version\":0}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL"));
        review(hr, own, "reject", "{\"remarks\":\"No\",\"version\":0}").andExpect(status().isForbidden());

        review(secondHr, own, "approve", "{\"version\":7}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
        review(secondHr, own, "approve", "{\"version\":0}").andExpect(status().isOk());
        review(secondHr, own, "approve", "{\"version\":1}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        review(secondHr, own, "reject", "{\"remarks\":\"Changed my mind\",\"version\":1}")
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        review(secondHr, 999999, "approve", "{\"version\":0}").andExpect(status().isNotFound());
        review(secondHr, own, "approve", "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.version").value("The correction version is required."));
        assertThat(notifications("CORRECTION_REVIEWED")).isEqualTo(1);
    }

    @Test
    void rejectionNeedsRemarksAndLeavesAttendanceUntouched() throws Exception {
        long id = submitted(alice, YESTERDAY);
        review(hr, id, "reject", "{\"remarks\":\" \",\"version\":0}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.remarks").value("Enter the reason for rejecting."));
        review(hr, id, "reject", "{\"remarks\":\"No gate entry that day\",\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reviewRemarks").value("No gate entry that day"));
        assertThat(records()).isZero();
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'CORRECTION_REJECTED'")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT title FROM notification WHERE type = 'CORRECTION_REVIEWED'").query(String.class)
                .single()).isEqualTo("Attendance correction rejected");
    }

    @Test
    @Tag("REQ-RBAC-02")
    void onlyTheRequesterCancelsAndOnlyWhilePending() throws Exception {
        long id = submitted(alice, YESTERDAY);
        mvc.perform(post("/api/attendance-corrections/" + id + "/cancel").with(as(hr)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/attendance-corrections/" + id + "/cancel").with(as(alice)).with(csrf()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/attendance-corrections/" + id + "/cancel").with(as(alice)).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        mvc.perform(post("/api/attendance-corrections/999999/cancel").with(as(alice)).with(csrf()))
                .andExpect(status().isNotFound());
        review(hr, id, "approve", "{\"version\":1}").andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    @Test
    @Tag("REQ-ATT-10")
    @Tag("REQ-WF-06")
    void parallelApprovalsApplyOnce() throws Exception {
        long id = submitted(alice, YESTERDAY);
        List<Integer> statuses = inParallel(5, () -> review(hr, id, "approve", "{\"version\":0}")
                .andReturn().getResponse().getStatus());
        assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
        assertThat(statuses).filteredOn(code -> code == 409).hasSize(4);
        assertThat(records()).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'CORRECTION_APPROVED'")).isEqualTo(1);
        assertThat(notifications("CORRECTION_REVIEWED")).isEqualTo(1);
    }
}
