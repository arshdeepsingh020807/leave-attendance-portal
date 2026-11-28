package com.leavedesk.leave.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

class ApprovalQueueIT extends LeaveIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    @Test
    @Tag("REQ-WF-08")
    void managerSeesTheirTeamsRequestsWithOverlappingTeamLeave() throws Exception {
        long overlapping = approved(teammate, "CL", MONDAY.plusDays(1), MONDAY.plusDays(2));
        long request = submitted(employee, "EL", MONDAY, MONDAY.plusDays(4));
        mvc.perform(get("/api/approvals/queue").with(as(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.items[0].request.id").value(request))
                .andExpect(jsonPath("$.items[0].stage").value("MANAGER"))
                .andExpect(jsonPath("$.items[0].overlaps", hasSize(1)))
                .andExpect(jsonPath("$.items[0].overlaps[0].employeeName").value(teammate.employee().getFullName()))
                .andExpect(jsonPath("$.items[0].overlaps[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.items[0].overlaps[0].startDate").value("2026-06-16"));
        assertThat(overlapping).isPositive();
        mvc.perform(get("/api/approvals/queue").with(as(hr))).andExpect(jsonPath("$.count").value(0));
        mvc.perform(get("/api/approvals/queue").with(as(employee))).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    @Tag("REQ-WF-08")
    @Tag("REQ-WF-03")
    void hrSeesManagerApprovedRequestsExceptTheirOwnAndThoseTheyApprovedAsManager() throws Exception {
        Person hrManager = person(engineering, null, Role.MANAGER, Role.HR);
        Person report = person(engineering, hrManager);
        long first = submitted(employee, "CL", MONDAY, MONDAY);
        long second = submitted(report, "CL", MONDAY, MONDAY);
        approve(manager, first).andExpect(status().isOk());
        approve(hrManager, second).andExpect(status().isOk());
        mvc.perform(get("/api/approvals/queue").with(as(hr)))
                .andExpect(jsonPath("$.items[*].request.id", contains((int) first, (int) second)))
                .andExpect(jsonPath("$.items[0].stage").value("HR"))
                .andExpect(jsonPath("$.items[0].overlaps").isEmpty());
        mvc.perform(get("/api/approvals/queue").with(as(hrManager)))
                .andExpect(jsonPath("$.items[*].request.id", contains((int) first)));
    }

    @Test
    @Tag("REQ-WF-03")
    void adminQueueHoldsHrStageRequestsOnlyWhenNoHrUserIsEligible() throws Exception {
        Person admin = person(engineering, null, Role.ADMIN);
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        approve(manager, id).andExpect(status().isOk());
        mvc.perform(get("/api/approvals/queue").with(as(admin))).andExpect(jsonPath("$.count").value(0));
        data.deactivate(hr);
        mvc.perform(get("/api/approvals/queue").with(as(admin)))
                .andExpect(jsonPath("$.items[0].request.id").value(id))
                .andExpect(jsonPath("$.items[0].stage").value("HR"));
    }

    @Test
    @Tag("REQ-WF-08")
    void queueQueriesDoNotGrowWithItsSize() throws Exception {
        submitted(employee, "CL", MONDAY, MONDAY);
        Statistics one = statistics();
        mvc.perform(get("/api/approvals/queue").with(as(manager))).andExpect(jsonPath("$.count").value(1));
        long single = one.getPrepareStatementCount();
        for (int i = 0; i < 5; i++) {
            submitted(person(engineering, manager), "CL", MONDAY.plusDays(i), MONDAY.plusDays(i));
        }
        Statistics many = statistics();
        mvc.perform(get("/api/approvals/queue").with(as(manager))).andExpect(jsonPath("$.count").value(6));
        assertThat(many.getPrepareStatementCount()).isEqualTo(single).isLessThanOrEqualTo(2);
    }
}
