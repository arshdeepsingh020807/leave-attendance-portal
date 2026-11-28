package com.leavedesk.employee;

/**
 * Domain events published (synchronously, inside the changing transaction) when an employee record changes in a
 * way other modules must react to. Listeners run in the same transaction, so a failure rolls the change back.
 */
public final class EmployeeEvents {

    private EmployeeEvents() {
    }

    /** Pending leave must be cancelled and future approved leave reversed. */
    public record Deactivated(long employeeId, long userId) {
    }

    /** Pending manager-stage requests now belong to the new manager, who should be told. */
    public record ManagerChanged(long employeeId, Long previousManagerId, Long newManagerId) {
    }
}
