package com.leavedesk.leave.workflow;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.leavedesk.employee.EmployeeEvents;
import com.leavedesk.holiday.HolidayChanged;

/**
 * Reacts to changes in other modules. The listeners are synchronous and join the publisher's transaction, so a
 * failure here rolls the original change back.
 */
@Component
class LeaveEventListener {

    private final LeaveWorkflow workflow;

    LeaveEventListener(LeaveWorkflow workflow) {
        this.workflow = workflow;
    }

    @EventListener
    void onDeactivated(EmployeeEvents.Deactivated event) {
        workflow.cancelForDeactivation(event.employeeId());
    }

    @EventListener
    void onManagerChanged(EmployeeEvents.ManagerChanged event) {
        if (event.newManagerId() != null) {
            workflow.notifyNewManager(event.employeeId());
        }
    }

    @EventListener
    void onHolidayChanged(HolidayChanged event) {
        workflow.requoteForHoliday(event.date(), event.description());
    }
}
