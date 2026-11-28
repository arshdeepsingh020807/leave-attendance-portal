package com.leavedesk.leave.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

class LeaveQueriesIT extends LeaveIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    @Test
    @Tag("REQ-RBAC-02")
    @Tag("REQ-RBAC-03")
    void listsAreScopedToSelfTeamOrEveryone() throws Exception {
        long mine = submitted(employee, "CL", MONDAY, MONDAY);
        submitted(teammate, "CL", MONDAY, MONDAY);
        Person stranger = person(engineering, outsider);
        submitted(stranger, "CL", MONDAY, MONDAY);

        mvc.perform(get("/api/leave-requests").with(as(employee)))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(mine))
                .andExpect(jsonPath("$.items[0].employee.employeeCode").value(employee.employee().getEmployeeCode()))
                .andExpect(jsonPath("$.items[0].leaveType.color").value("#2563eb"))
                .andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get("/api/leave-requests?scope=team").with(as(manager)))
                .andExpect(jsonPath("$.items", hasSize(2)));
        mvc.perform(get("/api/leave-requests?scope=team&employeeId=" + employee.employeeId()).with(as(manager)))
                .andExpect(jsonPath("$.items", hasSize(1)));
        mvc.perform(get("/api/leave-requests?scope=all").with(as(hr))).andExpect(jsonPath("$.totalItems").value(3));
        mvc.perform(get("/api/leave-requests?scope=all&employeeId=" + stranger.employeeId()).with(as(hr)))
                .andExpect(jsonPath("$.items", hasSize(1)));

        mvc.perform(get("/api/leave-requests?scope=team").with(as(employee))).andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-requests?scope=team&employeeId=" + stranger.employeeId()).with(as(manager)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-requests?scope=all").with(as(manager))).andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-requests?employeeId=" + teammate.employeeId()).with(as(employee)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/leave-requests?scope=everyone").with(as(employee))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/leave-requests")).andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("REQ-UI-06")
    void listFiltersSortAndPaginate() throws Exception {
        long first = submitted(employee, "CL", MONDAY, MONDAY);
        long second = submitted(employee, "SL", MONDAY.plusDays(7), MONDAY.plusDays(7));
        long third = submitted(employee, "EL", MONDAY.plusDays(14), MONDAY.plusDays(15));
        cancel(employee, third).andExpect(status().isOk());
        mvc.perform(get("/api/leave-requests?sort=startDate,asc").with(as(employee)))
                .andExpect(jsonPath("$.items[*].id", contains((int) first, (int) second, (int) third)));
        mvc.perform(get("/api/leave-requests?status=CANCELLED").with(as(employee)))
                .andExpect(jsonPath("$.items[*].id", contains((int) third)));
        mvc.perform(get("/api/leave-requests?from=2026-06-20&to=2026-06-25").with(as(employee)))
                .andExpect(jsonPath("$.items[*].id", contains((int) second)));
        mvc.perform(get("/api/leave-requests?leaveTypeId=" + typeId("CL")).with(as(employee)))
                .andExpect(jsonPath("$.items[*].id", contains((int) first)));
        mvc.perform(get("/api/leave-requests?size=2&page=1&sort=startDate,desc").with(as(employee)))
                .andExpect(jsonPath("$.items[*].id", contains((int) first)))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/leave-requests?sort=reason").with(as(employee))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/leave-requests?status=LOST").with(as(employee))).andExpect(status().isBadRequest());
    }

    @Test
    @Tag("REQ-UI-06")
    void listQueriesDoNotGrowWithTheNumberOfRows() throws Exception {
        submitted(employee, "CL", MONDAY, MONDAY);
        Statistics small = statistics();
        mvc.perform(get("/api/leave-requests?scope=all").with(as(hr))).andExpect(status().isOk());
        long fewRows = small.getPrepareStatementCount();
        for (int i = 0; i < 6; i++) {
            Person someone = person(data.department("D" + i + "X", "Department " + i), manager);
            submitted(someone, "UL", MONDAY.plusDays(7L * i), MONDAY.plusDays(7L * i));
        }
        Statistics large = statistics();
        mvc.perform(get("/api/leave-requests?scope=all").with(as(hr))).andExpect(jsonPath("$.items", hasSize(7)));
        assertThat(large.getPrepareStatementCount()).isEqualTo(fewRows).isLessThanOrEqualTo(2);
    }

    @Test
    @Tag("REQ-RBAC-02")
    @Tag("REQ-WF-04")
    void detailIsVisibleToTheApplicantTheirManagerAndHrOnly() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        mvc.perform(get("/api/leave-requests/" + id).with(as(employee)))
                .andExpect(jsonPath("$.reason").value("Family event"))
                .andExpect(jsonPath("$.allowedActions", contains("CANCEL")));
        mvc.perform(get("/api/leave-requests/" + id).with(as(manager)))
                .andExpect(jsonPath("$.allowedActions", contains("APPROVE", "REJECT")));
        mvc.perform(get("/api/leave-requests/" + id).with(as(hr)))
                .andExpect(jsonPath("$.allowedActions").isEmpty());
        mvc.perform(get("/api/leave-requests/" + id).with(as(teammate))).andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-requests/" + id).with(as(person(engineering, null, Role.MANAGER))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/leave-requests/424242").with(as(hr))).andExpect(status().isNotFound());
    }

    @Test
    @Tag("REQ-WF-03")
    void anAdministratorStandingInForHrCanOpenTheRequest() throws Exception {
        Person admin = person(engineering, null, Role.ADMIN);
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        approve(manager, id).andExpect(status().isOk());
        mvc.perform(get("/api/leave-requests/" + id).with(as(admin))).andExpect(status().isForbidden());
        data.deactivate(hr);
        mvc.perform(get("/api/leave-requests/" + id).with(as(admin)))
                .andExpect(jsonPath("$.allowedActions", contains("APPROVE", "REJECT")));
    }

    @Test
    @Tag("REQ-LV-04")
    void quoteShowsTheCostAvailableAndProjectedBalance() throws Exception {
        jdbc.sql("INSERT INTO holiday (holiday_date, name, type) VALUES ('2026-06-17', 'Founders day', 'PUBLIC')")
                .update();
        quote("CL", "2026-06-15", "2026-06-17", "FULL_DAY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(2.0))
                .andExpect(jsonPath("$.workingDates", contains("2026-06-15", "2026-06-16")))
                .andExpect(jsonPath("$.excludedDates[0].reason").value("HOLIDAY"))
                .andExpect(jsonPath("$.excludedDates[0].name").value("Founders day"))
                .andExpect(jsonPath("$.available").value(6.0))
                .andExpect(jsonPath("$.projected").value(4.0))
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.problems").isEmpty());
        quote("UL", "2026-06-13", "2026-06-15", "FULL_DAY")
                .andExpect(jsonPath("$.excludedDates[0].reason").value("WEEKEND"))
                .andExpect(jsonPath("$.available").doesNotExist())
                .andExpect(jsonPath("$.projected").doesNotExist());
    }

    @Test
    @Tag("REQ-LV-04")
    @Tag("REQ-LV-05")
    void quoteReportsEveryProblemWithoutFailing() throws Exception {
        quote("CL", "2026-12-28", "2027-01-04", "FIRST_HALF")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.days").value(0.0))
                .andExpect(jsonPath("$.available").doesNotExist())
                .andExpect(jsonPath("$.problems[*].code", contains("BUSINESS_RULE", "BUSINESS_RULE")));
        quote("CL", "2026-06-15", "2026-06-24", "FULL_DAY")
                .andExpect(jsonPath("$.problems[*].code", contains("BUSINESS_RULE", "INSUFFICIENT_BALANCE")))
                .andExpect(jsonPath("$.projected").value(-2.0));
        mvc.perform(post("/api/leave-requests/quote").with(as(employee)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{'leaveTypeId':1}".replace('\'', '"')))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.startDate").value("Enter a start date."));
        assertThat(jdbc.sql("SELECT count(*) FROM leave_request").query(Integer.class).single()).isZero();
    }

    private org.springframework.test.web.servlet.ResultActions quote(String code, String start, String end,
            String session) throws Exception {
        return mvc.perform(post("/api/leave-requests/quote").with(as(employee)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("{'leaveTypeId':%d,'startDate':'%s','endDate':'%s','session':'%s'}", typeId(code),
                        start, end, session)));
    }
}
