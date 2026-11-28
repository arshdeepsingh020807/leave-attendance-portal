package com.leavedesk.leave.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import com.leavedesk.employee.EmployeeEvents;
import com.leavedesk.leave.LeaveIntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

class EmployeeEventsIT extends LeaveIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 15);

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TransactionTemplate transactions;

    private void publish(Object event) {
        transactions.executeWithoutResult(status -> events.publishEvent(event));
    }

    @Test
    @Tag("REQ-EMP-05")
    @Tag("REQ-LV-13")
    void deactivationCancelsPendingAndFutureApprovedLeaveAsTheSystem() throws Exception {
        long pending = submitted(employee, "CL", MONDAY, MONDAY);
        long atHr = submitted(employee, "CL", MONDAY.plusDays(1), MONDAY.plusDays(1));
        approve(manager, atHr).andExpect(status().isOk());
        long future = approved(employee, "EL", MONDAY.plusDays(7), MONDAY.plusDays(8));
        long started = approved(employee, "SL", TODAY.minusDays(1), TODAY.plusDays(1));
        long rejected = submitted(employee, "UL", MONDAY.plusDays(14), MONDAY.plusDays(14));
        reject(manager, rejected).andExpect(status().isOk());

        publish(new EmployeeEvents.Deactivated(employee.employeeId(), employee.userId()));

        assertThat(statusOf(pending)).isEqualTo("CANCELLED");
        assertThat(statusOf(atHr)).isEqualTo("CANCELLED");
        assertThat(statusOf(future)).isEqualTo("CANCELLED");
        assertThat(statusOf(started)).isEqualTo("APPROVED");
        assertThat(statusOf(rejected)).isEqualTo("REJECTED_BY_MANAGER");
        assertThat(ledgerTypes(pending)).endsWith("RELEASE");
        assertThat(ledgerTypes(future)).endsWith("REVERSAL");
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM leave_approval
                        WHERE action = 'CANCEL' AND actor_id IS NULL AND acting_role = 'SYSTEM'
                          AND remarks = 'Employee deactivated'""").query(Integer.class).single()).isEqualTo(3);
        assertThat(notifications(manager, "LEAVE_CANCELLED")).isEqualTo(2);
        assertThat(notifications(hr, "LEAVE_CANCELLED")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT actor_label FROM audit_log WHERE action = 'LEAVE_CANCEL' LIMIT 1")
                .query(String.class).single()).isEqualTo("system");
    }

    @Test
    @Tag("REQ-EMP-05")
    void aFailingListenerRollsTheDeactivationBack() throws Exception {
        long pending = submitted(employee, "CL", MONDAY, MONDAY);
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            events.publishEvent(new EmployeeEvents.Deactivated(employee.employeeId(), employee.userId()));
            throw new IllegalStateException("Deactivation failed later");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(statusOf(pending)).isEqualTo("PENDING_MANAGER");
        assertThat(balance(employee, "CL", 2026, "pending")).isEqualByComparingTo("1");
    }

    @Test
    @Tag("REQ-EMP-04")
    @Tag("REQ-WF-02")
    @Tag("REQ-WF-07")
    void aNewManagerHearsAboutRequestsAwaitingThem() throws Exception {
        Person newManager = person(engineering, null, Role.MANAGER);
        long waiting = submitted(employee, "CL", MONDAY, MONDAY);
        long atHr = submitted(employee, "CL", MONDAY.plusDays(1), MONDAY.plusDays(1));
        approve(manager, atHr).andExpect(status().isOk());
        jdbc.sql("UPDATE employee SET manager_id = ? WHERE id = ?")
                .params(newManager.employeeId(), employee.employeeId()).update();
        publish(new EmployeeEvents.ManagerChanged(employee.employeeId(), manager.employeeId(),
                newManager.employeeId()));
        publish(new EmployeeEvents.ManagerChanged(employee.employeeId(), manager.employeeId(),
                newManager.employeeId()));
        assertThat(notifications(newManager, "LEAVE_AWAITING_REVIEW")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT link FROM notification WHERE user_id = ?").param(newManager.userId())
                .query(String.class).single()).isEqualTo("/leave/requests/" + waiting);
        approve(newManager, waiting).andExpect(status().isOk());

        jdbc.sql("UPDATE employee SET manager_id = NULL WHERE id = ?").param(teammate.employeeId()).update();
        publish(new EmployeeEvents.ManagerChanged(teammate.employeeId(), manager.employeeId(), null));
        assertThat(jdbc.sql("SELECT count(*) FROM notification WHERE type = 'LEAVE_AWAITING_REVIEW'")
                .query(Integer.class).single()).isEqualTo(5);
    }
}
