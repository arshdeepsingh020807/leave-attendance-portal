package com.leavedesk.leave.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

class LeaveWorkflowIT extends LeaveIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    @Test
    @Tag("REQ-WF-01")
    @Tag("REQ-WF-04")
    @Tag("REQ-WF-07")
    @Tag("REQ-LV-07")
    void managerThenHrApprovalDeductsTheDaysAndNotifiesEveryone() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY.plusDays(1));
        approve(manager, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_HR"))
                .andExpect(jsonPath("$.decidedAt").doesNotExist())
                .andExpect(jsonPath("$.timeline[1].actingRole").value("MANAGER"))
                .andExpect(jsonPath("$.timeline[1].fromStatus").value("PENDING_MANAGER"));
        assertThat(notifications(employee, "LEAVE_APPROVED_BY_MANAGER")).isEqualTo(1);
        assertThat(notifications(hr, "LEAVE_AWAITING_REVIEW")).isEqualTo(1);

        act(hr, id, "approve", "{'remarks':'Enjoy','version':" + version(id) + "}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedAt").exists())
                .andExpect(jsonPath("$.timeline[2].actingRole").value("HR"))
                .andExpect(jsonPath("$.timeline[2].remarks").value("Enjoy"))
                .andExpect(jsonPath("$.timeline[2].actor.name").value(hr.employee().getFullName()))
                .andExpect(jsonPath("$.balance.used").value(2.0))
                .andExpect(jsonPath("$.balance.pending").value(0.0));
        assertThat(ledgerTypes(id)).containsExactly("RESERVE", "RELEASE", "DEDUCT");
        assertThat(notifications(employee, "LEAVE_APPROVED")).isEqualTo(1);
        assertThat(notifications(manager, "LEAVE_APPROVED")).isEqualTo(1);
        assertThat(auditRows("LEAVE_MANAGER_APPROVE", id)).isEqualTo(1);
        assertThat(auditRows("LEAVE_HR_APPROVE", id)).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM leave_approval WHERE request_id = ?").param(id)
                .query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    @Tag("REQ-LV-07")
    @Tag("REQ-WF-07")
    void rejectionAtEitherStageReleasesTheReservation() throws Exception {
        long byManager = submitted(employee, "CL", MONDAY, MONDAY);
        reject(manager, byManager).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED_BY_MANAGER"))
                .andExpect(jsonPath("$.timeline[1].remarks").value("Team is short-staffed"));
        long byHr = submitted(employee, "CL", MONDAY.plusDays(1), MONDAY.plusDays(1));
        approve(manager, byHr).andExpect(status().isOk());
        reject(hr, byHr).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED_BY_HR"));
        assertThat(ledgerTypes(byManager)).containsExactly("RESERVE", "RELEASE");
        assertThat(ledgerTypes(byHr)).containsExactly("RESERVE", "RELEASE");
        assertThat(balance(employee, "CL", 2026, "pending")).isEqualByComparingTo("0");
        assertThat(notifications(employee, "LEAVE_REJECTED")).isEqualTo(2);
    }

    @Test
    @Tag("REQ-WF-04")
    void rejectionNeedsRemarksAndActionsNeedAVersion() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        act(manager, id, "reject", "{'remarks':' ','version':0}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.remarks").exists());
        act(manager, id, "approve", "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.version").value("The request version is required."));
        assertThat(statusOf(id)).isEqualTo("PENDING_MANAGER");
    }

    @Test
    @Tag("REQ-WF-05")
    void hrCannotSkipTheManagerStage() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        approve(hr, id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        reject(hr, id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        assertThat(statusOf(id)).isEqualTo("PENDING_MANAGER");
    }

    @Test
    @Tag("REQ-WF-06")
    void decidedRequestsCannotBeDecidedAgain() throws Exception {
        long id = approved(employee, "CL", MONDAY, MONDAY);
        approve(hr, id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        approve(manager, id).andExpect(status().isConflict());
        reject(hr, id).andExpect(status().isConflict());
        cancel(employee, id).andExpect(status().isOk());
        cancel(employee, id).andExpect(status().isConflict());
        approve(manager, id).andExpect(status().isConflict());
    }

    @Test
    @Tag("REQ-WF-06")
    void staleVersionIsRejected() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        act(manager, id, "approve", "{'version':7}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));
        assertThat(statusOf(id)).isEqualTo("PENDING_MANAGER");
    }

    @Test
    @Tag("REQ-RBAC-04")
    void nobodyReviewsTheirOwnRequest() throws Exception {
        Person hrManager = person(engineering, null, Role.MANAGER, Role.HR);
        Person report = person(engineering, hrManager);
        long own = submitted(withManager(hr), "CL", MONDAY, MONDAY);
        approve(hr, own).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL"));
        long reportRequest = submitted(report, "CL", MONDAY, MONDAY);
        approve(hrManager, reportRequest).andExpect(status().isOk());
        approve(hrManager, reportRequest).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("another HR user")));
        approve(hr, reportRequest).andExpect(status().isOk());
    }

    private Person withManager(Person person) {
        jdbc.sql("UPDATE employee SET manager_id = ? WHERE id = ?").params(manager.employeeId(), person.employeeId())
                .update();
        return person;
    }

    @Test
    @Tag("REQ-RBAC-03")
    @Tag("REQ-WF-02")
    void onlyTheCurrentManagerDecidesTheManagerStage() throws Exception {
        Person otherManager = person(engineering, null, Role.MANAGER);
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        approve(otherManager, id).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        approve(teammate, id).andExpect(status().isForbidden());
        jdbc.sql("UPDATE employee SET manager_id = ? WHERE id = ?")
                .params(otherManager.employeeId(), employee.employeeId()).update();
        approve(manager, id).andExpect(status().isForbidden());
        approve(otherManager, id).andExpect(status().isOk());
    }

    @Test
    @Tag("REQ-WF-03")
    @Tag("REQ-RBAC-05")
    void adminStandsInForHrOnlyWhenNoHrUserIsEligible() throws Exception {
        Person admin = person(engineering, null, Role.ADMIN);
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        approve(admin, id).andExpect(status().isForbidden());
        approve(manager, id).andExpect(status().isOk());
        approve(admin, id).andExpect(status().isForbidden());

        data.deactivate(hr);
        approve(admin, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.timeline[2].actingRole").value("ADMIN_AS_HR"));
        assertThat(jdbc.sql("SELECT summary FROM audit_log WHERE action = 'LEAVE_HR_APPROVE'").query(String.class)
                .single()).contains("administrator acting as HR");
        assertThat(jdbc.sql("SELECT after_data->>'actingRole' FROM audit_log WHERE action = 'LEAVE_HR_APPROVE'")
                .query(String.class).single()).isEqualTo("ADMIN_AS_HR");
    }

    @Test
    @Tag("REQ-WF-07")
    void hrStageNotificationGoesToAdminsWhenNoHrUserExists() throws Exception {
        Person admin = person(engineering, null, Role.ADMIN);
        data.deactivate(hr);
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        approve(manager, id).andExpect(status().isOk());
        assertThat(notifications(admin, "LEAVE_AWAITING_REVIEW")).isEqualTo(1);
        assertThat(notifications(hr, "LEAVE_AWAITING_REVIEW")).isZero();
    }

    @Test
    @Tag("REQ-RBAC-02")
    void outsidersCannotActOnOrSeeTheRequest() throws Exception {
        long id = submitted(employee, "CL", MONDAY, MONDAY);
        cancel(teammate, id).andExpect(status().isForbidden());
        approve(outsider, id).andExpect(status().isForbidden());
        act(teammate, id, "curtail", "{'newEndDate':'2026-06-15','remarks':'Back early','version':0}")
                .andExpect(status().isForbidden());
        act(manager, 9999, "approve", "{'version':0}").andExpect(status().isNotFound());
    }
}
