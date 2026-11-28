package com.leavedesk.leave.request;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.leavedesk.employee.Employee;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.request.domain.ActingRole;
import com.leavedesk.leave.request.domain.LeaveDuration.ExcludedDate;
import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveSession;
import com.leavedesk.leave.request.domain.LeaveStatus;
import com.leavedesk.leave.request.domain.SubmissionRules.Problem;
import com.leavedesk.leave.type.LeaveType;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the leave request API. */
public final class LeaveRequestDtos {

    private LeaveRequestDtos() {
    }

    public record QuoteRequest(
            @NotNull(message = "Choose a leave type.") Long leaveTypeId,
            @NotNull(message = "Enter a start date.") LocalDate startDate,
            @NotNull(message = "Enter an end date.") LocalDate endDate,
            LeaveSession session) {

        @AssertTrue(message = "The end date cannot be before the start date.")
        public boolean isRangeOrdered() {
            return startDate == null || endDate == null || !endDate.isBefore(startDate);
        }

        public LeaveSession sessionOrDefault() {
            return session == null ? LeaveSession.FULL_DAY : session;
        }
    }

    public record SubmitRequest(
            @NotNull(message = "Choose a leave type.") Long leaveTypeId,
            @NotNull(message = "Enter a start date.") LocalDate startDate,
            @NotNull(message = "Enter an end date.") LocalDate endDate,
            LeaveSession session,
            @NotBlank(message = "Enter a reason.")
            @Size(min = 3, max = 1000, message = "The reason must be 3 to 1000 characters.") String reason) {

        @AssertTrue(message = "The end date cannot be before the start date.")
        public boolean isRangeOrdered() {
            return startDate == null || endDate == null || !endDate.isBefore(startDate);
        }

        public QuoteRequest quote() {
            return new QuoteRequest(leaveTypeId, startDate, endDate, session);
        }
    }

    public record ActionRequest(
            @Size(max = 1000, message = "Remarks can be at most 1000 characters.") String remarks,
            @NotNull(message = "The request version is required.") Integer version) {
    }

    public record RejectRequest(
            @NotBlank(message = "Enter the reason for rejecting.")
            @Size(min = 3, max = 1000, message = "Remarks must be 3 to 1000 characters.") String remarks,
            @NotNull(message = "The request version is required.") Integer version) {
    }

    public record CurtailRequest(
            @NotNull(message = "Enter the new end date.") LocalDate newEndDate,
            @NotBlank(message = "Enter the reason for shortening the leave.")
            @Size(min = 3, max = 1000, message = "Remarks must be 3 to 1000 characters.") String remarks,
            @NotNull(message = "The request version is required.") Integer version) {
    }

    public record QuoteResponse(BigDecimal days, List<LocalDate> workingDates, List<ExcludedDate> excludedDates,
            BigDecimal available, BigDecimal projected, boolean valid, List<Problem> problems) {
    }

    public record EmployeeRef(long id, String name, String employeeCode, String department) {

        static EmployeeRef of(Employee employee) {
            return new EmployeeRef(employee.getId(), employee.getFullName(), employee.getEmployeeCode(),
                    employee.getDepartment().getName());
        }
    }

    public record TypeRef(long id, String code, String name, String color) {

        static TypeRef of(LeaveType type) {
            return new TypeRef(type.getId(), type.getCode(), type.getName(), type.getColor());
        }
    }

    public record Item(long id, EmployeeRef employee, TypeRef leaveType, LocalDate startDate, LocalDate endDate,
            LeaveSession session, BigDecimal days, LeaveStatus status, Instant submittedAt) {

        public static Item of(LeaveRequest request) {
            return new Item(request.getId(), EmployeeRef.of(request.getEmployee()),
                    TypeRef.of(request.getLeaveType()), request.getStartDate(), request.getEndDate(),
                    request.getSession(), request.getDays(), request.getStatus(), request.getSubmittedAt());
        }
    }

    public record ActorRef(long id, String name) {
    }

    public record TimelineEntry(String action, ActingRole actingRole, ActorRef actor, LeaveStatus fromStatus,
            LeaveStatus toStatus, String remarks, Instant at) {

        static TimelineEntry of(ApprovalLog.Entry entry) {
            return new TimelineEntry(entry.action(), entry.actingRole(),
                    entry.actorEmployeeId() == null ? null : new ActorRef(entry.actorEmployeeId(), entry.actorName()),
                    entry.fromStatus(), entry.toStatus(), entry.remarks(), entry.at());
        }
    }

    public record BalanceView(long balanceId, int year, BigDecimal allocated, BigDecimal carried,
            BigDecimal adjusted, BigDecimal used, BigDecimal pending, BigDecimal available) {

        static BalanceView of(Balance balance) {
            return new BalanceView(balance.id(), balance.year(), balance.allocated(), balance.carried(),
                    balance.adjusted(), balance.used(), balance.pending(), balance.availableOrNull());
        }
    }

    public enum AllowedAction { APPROVE, REJECT, CANCEL, CURTAIL }

    public record Detail(long id, EmployeeRef employee, TypeRef leaveType, LocalDate startDate, LocalDate endDate,
            LeaveSession session, BigDecimal days, LeaveStatus status, Instant submittedAt, String reason,
            LocalDate originalEndDate, Instant decidedAt, int version, List<TimelineEntry> timeline,
            BalanceView balance, List<AllowedAction> allowedActions) {
    }
}
