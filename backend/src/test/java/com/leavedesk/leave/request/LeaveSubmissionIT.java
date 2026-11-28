package com.leavedesk.leave.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.HolidayRepository;
import com.leavedesk.holiday.HolidayType;
import com.leavedesk.leave.LeaveIntegrationTest;

import org.springframework.beans.factory.annotation.Autowired;

class LeaveSubmissionIT extends LeaveIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    @Autowired
    private HolidayRepository holidays;

    @Test
    @Tag("REQ-LV-07")
    @Tag("REQ-WF-04")
    @Tag("REQ-WF-07")
    void submissionReservesDaysRecordsHistoryAuditAndNotifies() throws Exception {
        submit(employee, "CL", MONDAY, MONDAY.plusDays(1), "FULL_DAY")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_MANAGER"))
                .andExpect(jsonPath("$.days").value(2.0))
                .andExpect(jsonPath("$.originalEndDate").value("2026-06-16"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.employee.department").value("Engineering"))
                .andExpect(jsonPath("$.leaveType.code").value("CL"))
                .andExpect(jsonPath("$.timeline[0].action").value("SUBMIT"))
                .andExpect(jsonPath("$.timeline[0].actingRole").value("EMPLOYEE"))
                .andExpect(jsonPath("$.timeline[0].actor.id").value(employee.employeeId()))
                .andExpect(jsonPath("$.timeline[0].fromStatus").doesNotExist())
                .andExpect(jsonPath("$.timeline[0].toStatus").value("PENDING_MANAGER"))
                .andExpect(jsonPath("$.balance.pending").value(2.0))
                .andExpect(jsonPath("$.balance.available").value(4.0))
                .andExpect(jsonPath("$.allowedActions[0]").value("CANCEL"));
        long id = jdbc.sql("SELECT id FROM leave_request").query(Long.class).single();
        assertThat(ledgerTypes(id)).containsExactly("RESERVE");
        assertThat(balance(employee, "CL", 2026, "pending")).isEqualByComparingTo("2");
        assertThat(auditRows("LEAVE_SUBMIT", id)).isEqualTo(1);
        assertThat(notifications(employee, "LEAVE_SUBMITTED")).isEqualTo(1);
        assertThat(notifications(manager, "LEAVE_AWAITING_REVIEW")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT link FROM notification WHERE user_id = ?").param(manager.userId())
                .query(String.class).single()).isEqualTo("/leave/requests/" + id);
    }

    @Test
    @Tag("REQ-LV-03")
    void weekendsAndHolidaysAreNotCharged() throws Exception {
        holidays.save(new Holiday(MONDAY.plusDays(2), "Founders day", HolidayType.ORGANIZATIONAL, null));
        long id = submitted(employee, "EL", MONDAY, MONDAY.plusDays(7));
        assertThat(jdbc.sql("SELECT days FROM leave_request WHERE id = ?").param(id).query(BigDecimal.class)
                .single()).isEqualByComparingTo("5");
    }

    @Test
    @Tag("REQ-LV-03")
    @Tag("REQ-LV-05")
    void morningAndAfternoonOfTheSameDayDoNotOverlapButAFullDayDoes() throws Exception {
        submitted(employee, "CL", MONDAY, MONDAY, "FIRST_HALF");
        long afternoon = submitted(employee, "CL", MONDAY, MONDAY, "SECOND_HALF");
        assertThat(balance(employee, "CL", 2026, "pending")).isEqualByComparingTo("1");
        assertThat(jdbc.sql("SELECT days FROM leave_request WHERE id = ?").param(afternoon).query(BigDecimal.class)
                .single()).isEqualByComparingTo("0.5");
        submit(employee, "SL", MONDAY, MONDAY, "FIRST_HALF")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LEAVE_OVERLAP"));
        submit(employee, "UL", MONDAY.minusDays(3), MONDAY, "FULL_DAY")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LEAVE_OVERLAP"));
    }

    @Test
    @Tag("REQ-LV-05")
    void overlapWithAnotherEmployeeIsAllowedAndCancelledLeaveFreesTheDates() throws Exception {
        long first = submitted(employee, "CL", MONDAY, MONDAY);
        submitted(teammate, "CL", MONDAY, MONDAY);
        cancel(employee, first).andExpect(status().isOk());
        submitted(employee, "CL", MONDAY, MONDAY);
    }

    @Test
    @Tag("REQ-LV-05")
    void businessRulesAreEnforcedWithClearMessages() throws Exception {
        submit(employee, "CL", LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1), "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE"))
                .andExpect(jsonPath("$.detail").value(containsString("Split the request at 31 December")));
        submit(employee, "CL", TODAY.minusDays(1), TODAY.minusDays(1), "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Casual leave cannot start in the past."));
        submit(employee, "CL", MONDAY, MONDAY.plusDays(3), "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("at most 3 working days")));
        submit(employee, "CL", LocalDate.of(2026, 6, 13), LocalDate.of(2026, 6, 14), "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("The selected dates contain no working days."));
        submit(employee, "CL", LocalDate.of(2026, 6, 13), LocalDate.of(2026, 6, 13), "FIRST_HALF")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("The selected dates contain no working days."));
        submit(employee, "CL", MONDAY, MONDAY.plusDays(1), "FIRST_HALF")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("A half day must start and end on the same date."));
        jdbc.sql("UPDATE leave_type SET allow_half_day = FALSE WHERE code = 'EL'").update();
        submit(employee, "EL", MONDAY, MONDAY, "SECOND_HALF")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Earned leave cannot be taken as a half day."));
        jdbc.sql("UPDATE leave_type SET active = FALSE WHERE code = 'EL'").update();
        submit(employee, "EL", MONDAY, MONDAY, "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Earned leave is no longer offered."));
        assertThat(jdbc.sql("SELECT count(*) FROM leave_request").query(Integer.class).single()).isZero();
    }

    @Test
    @Tag("REQ-LV-05")
    void sickLeaveCanBeBackDatedWithinItsLimit() throws Exception {
        submitted(employee, "SL", TODAY.minusDays(7), TODAY.minusDays(7));
        submit(employee, "SL", TODAY.minusDays(8), TODAY.minusDays(8), "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("at most 7 days in the past")));
    }

    @Test
    @Tag("REQ-LV-05")
    void employeesWithoutAManagerCannotApply() throws Exception {
        submit(outsider, "CL", MONDAY, MONDAY, "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NO_MANAGER"));
    }

    @Test
    @Tag("REQ-LV-05")
    void inactiveEmployeesCannotApply() throws Exception {
        jdbc.sql("UPDATE employee SET status = 'INACTIVE' WHERE id = ?").param(employee.employeeId()).update();
        submit(employee, "CL", MONDAY, MONDAY, "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Your employee record is inactive."));
    }

    @Test
    @Tag("REQ-LV-06")
    void insufficientBalanceIsRejected() throws Exception {
        submitted(employee, "CL", MONDAY, MONDAY.plusDays(2));
        submitted(employee, "CL", MONDAY.plusDays(7), MONDAY.plusDays(9));
        submit(employee, "CL", MONDAY.plusDays(14), MONDAY.plusDays(14), "FULL_DAY")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.detail").value(
                        "You have 0.00 days of Casual leave available; this request needs 1.00."));
    }

    @Test
    @Tag("REQ-LV-11")
    void unpaidLeaveNeedsNoBalanceButIsTracked() throws Exception {
        long id = submitted(employee, "UL", MONDAY, MONDAY.plusDays(18));
        approve(manager, id).andExpect(status().isOk());
        approve(hr, id).andExpect(status().isOk()).andExpect(jsonPath("$.balance.available").doesNotExist());
        assertThat(ledgerTypes(id)).containsExactly("RESERVE", "RELEASE", "DEDUCT");
        assertThat(balance(employee, "UL", 2026, "used")).isEqualByComparingTo("15");
        assertThat(jdbc.sql("SELECT capped FROM leave_balance WHERE employee_id = ? AND leave_type_id = ?")
                .params(employee.employeeId(), typeId("UL")).query(Boolean.class).single()).isFalse();
    }

    @Test
    @Tag("REQ-LV-05")
    void malformedRequestsAreValidationErrors() throws Exception {
        mvc.perform(post("/api/leave-requests").with(as(employee)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("{'leaveTypeId':%d,'startDate':'2026-06-16','endDate':'2026-06-15','reason':'x'}",
                                typeId("CL"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.reason").value("The reason must be 3 to 1000 characters."))
                .andExpect(jsonPath("$.errors.rangeOrdered").value("The end date cannot be before the start date."));
        mvc.perform(post("/api/leave-requests").with(as(employee)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("{'leaveTypeId':999,'startDate':'2026-06-16','endDate':'2026-06-16',"
                                + "'reason':'Family'}")))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/leave-requests").with(as(employee)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("{'leaveTypeId':%d,'startDate':'2101-06-16','endDate':'2101-06-16',"
                                + "'reason':'Family'}", typeId("CL"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Tag("REQ-AUTH-08")
    void submissionRequiresSignInAndCsrf() throws Exception {
        mvc.perform(post("/api/leave-requests").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/leave-requests").with(as(employee)).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isForbidden());
    }
}
