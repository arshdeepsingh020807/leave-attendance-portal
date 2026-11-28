package com.leavedesk.leave.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.leave.LeaveIntegrationTest;

class CancelAndCurtailIT extends LeaveIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    @Test
    @Tag("REQ-LV-13")
    @Tag("REQ-WF-07")
    void cancellingPendingLeaveReleasesItAndTellsTheReviewer() throws Exception {
        long atManager = submitted(employee, "CL", MONDAY, MONDAY);
        cancel(employee, atManager).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.allowedActions").isEmpty());
        long atHr = submitted(employee, "CL", MONDAY, MONDAY);
        approve(manager, atHr).andExpect(status().isOk());
        act(employee, atHr, "cancel", "{'remarks':'Plans changed','version':" + version(atHr) + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.timeline[2].remarks").value("Plans changed"));
        assertThat(ledgerTypes(atManager)).containsExactly("RESERVE", "RELEASE");
        assertThat(ledgerTypes(atHr)).containsExactly("RESERVE", "RELEASE");
        assertThat(notifications(manager, "LEAVE_CANCELLED")).isEqualTo(1);
        assertThat(notifications(hr, "LEAVE_CANCELLED")).isEqualTo(1);
        assertThat(auditRows("LEAVE_CANCEL", atHr)).isEqualTo(1);
    }

    @Test
    @Tag("REQ-LV-13")
    void approvedLeaveCanBeCancelledOnlyBeforeItStarts() throws Exception {
        long future = approved(employee, "CL", MONDAY, MONDAY.plusDays(1));
        cancel(employee, future).andExpect(status().isOk());
        assertThat(ledgerTypes(future)).containsExactly("RESERVE", "RELEASE", "DEDUCT", "REVERSAL");
        assertThat(balance(employee, "CL", 2026, "used")).isEqualByComparingTo("0");

        long startsToday = approved(employee, "SL", TODAY, TODAY);
        cancel(employee, startsToday).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(Matchers.containsString("Ask HR to shorten it")));
        assertThat(statusOf(startsToday)).isEqualTo("APPROVED");
    }

    @Test
    @Tag("REQ-LV-14")
    @Tag("REQ-WF-07")
    void hrShortensStartedLeaveAndTheUnusedDaysReturn() throws Exception {
        setToday(LocalDate.of(2026, 6, 1));
        long id = approved(employee, "EL", LocalDate.of(2026, 6, 8), LocalDate.of(2026, 6, 12));
        setToday(TODAY);
        mvc.perform(get("/api/leave-requests/" + id).with(as(hr)))
                .andExpect(jsonPath("$.allowedActions[0]").value("CURTAIL"));
        act(hr, id, "curtail", "{'newEndDate':'2026-06-10','remarks':'Returned early','version':" + version(id) + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.endDate").value("2026-06-10"))
                .andExpect(jsonPath("$.originalEndDate").value("2026-06-12"))
                .andExpect(jsonPath("$.days").value(3.0))
                .andExpect(jsonPath("$.timeline[3].action").value("CURTAIL"));
        assertThat(ledgerTypes(id)).containsExactly("RESERVE", "RELEASE", "DEDUCT", "REVERSAL");
        assertThat(balance(employee, "EL", 2026, "used")).isEqualByComparingTo("3");
        assertThat(notifications(employee, "LEAVE_UPDATED")).isEqualTo(1);
        assertThat(auditRows("LEAVE_CURTAIL", id)).isEqualTo(1);
    }

    @Test
    @Tag("REQ-LV-14")
    void curtailingRules() throws Exception {
        setToday(LocalDate.of(2026, 6, 1));
        long started = approved(employee, "EL", LocalDate.of(2026, 6, 8), LocalDate.of(2026, 6, 12));
        long future = approved(employee, "EL", MONDAY, MONDAY.plusDays(1));
        long pending = submitted(employee, "CL", MONDAY.plusDays(7), MONDAY.plusDays(7));
        setToday(TODAY);
        String body = "{'newEndDate':'%s','remarks':'Back early','version':%d}";
        act(employee, started, "curtail", body.formatted("2026-06-10", version(started)))
                .andExpect(status().isForbidden());
        act(hr, future, "curtail", body.formatted("2026-06-15", version(future)))
                .andExpect(status().isUnprocessableContent());
        act(hr, pending, "curtail", body.formatted("2026-06-22", version(pending)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        act(hr, started, "curtail", body.formatted("2026-06-12", version(started)))
                .andExpect(status().isUnprocessableContent());
        act(hr, started, "curtail", body.formatted("2026-06-07", version(started)))
                .andExpect(status().isUnprocessableContent());
        act(hr, started, "curtail", body.formatted("2026-06-10", 99))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        act(hr, started, "curtail", "{'newEndDate':'2026-06-10','version':" + version(started) + "}")
                .andExpect(status().isBadRequest());
        assertThat(balance(employee, "EL", 2026, "used")).isEqualByComparingTo("7");
    }

    @Test
    @Tag("REQ-LV-14")
    @Tag("REQ-RBAC-04")
    void hrCannotShortenTheirOwnLeave() throws Exception {
        jdbc.sql("UPDATE employee SET manager_id = ? WHERE id = ?").params(manager.employeeId(), hr.employeeId())
                .update();
        var otherHr = person(engineering, null, com.leavedesk.user.Role.HR);
        setToday(LocalDate.of(2026, 6, 1));
        long id = submitted(hr, "EL", LocalDate.of(2026, 6, 8), LocalDate.of(2026, 6, 12));
        approve(manager, id).andExpect(status().isOk());
        approve(otherHr, id).andExpect(status().isOk());
        setToday(TODAY);
        act(hr, id, "curtail", "{'newEndDate':'2026-06-10','remarks':'Back early','version':" + version(id) + "}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL"));
    }

    @Test
    @Tag("REQ-LV-14")
    void cuttingOnlyNonWorkingDaysReturnsNothing() throws Exception {
        setToday(LocalDate.of(2026, 6, 1));
        long id = approved(employee, "UL", LocalDate.of(2026, 6, 5), LocalDate.of(2026, 6, 8));
        setToday(LocalDate.of(2026, 6, 6));
        act(hr, id, "curtail", "{'newEndDate':'2026-06-07','remarks':'Back early','version':" + version(id) + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.days").value(1.0));
        act(hr, id, "curtail", "{'newEndDate':'2026-06-06','remarks':'Again','version':" + version(id) + "}")
                .andExpect(status().isOk());
        assertThat(ledgerTypes(id)).containsExactly("RESERVE", "RELEASE", "DEDUCT", "REVERSAL");
        assertThat(notifications(employee, "LEAVE_UPDATED")).isEqualTo(2);
    }
}
