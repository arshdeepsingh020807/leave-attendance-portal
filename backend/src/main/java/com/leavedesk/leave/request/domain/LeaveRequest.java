package com.leavedesk.leave.request.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.leavedesk.employee.Employee;
import com.leavedesk.leave.type.LeaveType;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A leave request. Its status only changes through the leave workflow, which applies {@link LeaveTransitions}; the
 * database's generated {@code period} column and exclusion constraint prevent overlapping active requests.
 */
@Entity
@Table(name = "leave_request")
public class LeaveRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "leave_type_id")
    private LeaveType leaveType;

    private LocalDate startDate;
    private LocalDate endDate;
    private LocalDate originalEndDate;

    @Enumerated(EnumType.STRING)
    private LeaveSession session;

    private BigDecimal days;
    private String reason;

    @Enumerated(EnumType.STRING)
    private LeaveStatus status;

    private Instant submittedAt;
    private Instant decidedAt;
    private Instant updatedAt;

    @Version
    private int version;

    protected LeaveRequest() {
    }

    public LeaveRequest(Employee employee, LeaveType leaveType, LocalDate startDate, LocalDate endDate,
            LeaveSession session, BigDecimal days, String reason, Instant submittedAt) {
        this.employee = employee;
        this.leaveType = leaveType;
        this.startDate = startDate;
        this.endDate = endDate;
        this.originalEndDate = endDate;
        this.session = session;
        this.days = days;
        this.reason = reason;
        this.status = LeaveTransitions.initial();
        this.submittedAt = submittedAt;
        this.updatedAt = submittedAt;
    }

    /** Applies a transition the workflow has already validated against the transition table. */
    public void moveTo(LeaveStatus next, Instant at) {
        if (next != status && next != LeaveStatus.PENDING_HR) {
            decidedAt = at;
        }
        status = next;
        updatedAt = at;
    }

    /** Changes the covered range and cost, as curtailment and holiday re-quotes do. */
    public void reprice(LocalDate newEndDate, BigDecimal newDays, Instant at) {
        endDate = newEndDate;
        days = newDays;
        updatedAt = at;
    }

    public int year() {
        return startDate.getYear();
    }

    /** Pending requests can always be withdrawn; approved leave only before it starts. */
    public boolean cancellableOn(LocalDate today) {
        return status.isPending() || status == LeaveStatus.APPROVED && startDate.isAfter(today);
    }

    /** Approved full-day leave that has started and has at least one day left to cut. */
    public boolean curtailableOn(LocalDate today) {
        return status == LeaveStatus.APPROVED && session == LeaveSession.FULL_DAY && !startDate.isAfter(today)
                && endDate.isAfter(startDate);
    }

    public Long getId() { return id; }
    public Employee getEmployee() { return employee; }
    public LeaveType getLeaveType() { return leaveType; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public LocalDate getOriginalEndDate() { return originalEndDate; }
    public LeaveSession getSession() { return session; }
    public BigDecimal getDays() { return days; }
    public String getReason() { return reason; }
    public LeaveStatus getStatus() { return status; }
    public Instant getSubmittedAt() { return submittedAt; }
    public Instant getDecidedAt() { return decidedAt; }
    public int getVersion() { return version; }
}
