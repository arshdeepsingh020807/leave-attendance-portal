package com.leavedesk.attendance.correction.domain;

import java.time.Instant;
import java.time.LocalDate;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.employee.Employee;

import jakarta.persistence.Column;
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

/** An employee's request to set the check-in and check-out of a past work date. */
@Entity
@Table(name = "attendance_correction")
public class AttendanceCorrection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", updatable = false)
    private Employee employee;

    @Column(updatable = false)
    private LocalDate workDate;

    @Column(updatable = false)
    private Instant requestedCheckIn;

    @Column(updatable = false)
    private Instant requestedCheckOut;

    @Column(updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    private CorrectionStatus status = CorrectionStatus.PENDING;

    private Long reviewerId;
    private String reviewRemarks;
    private Instant reviewedAt;

    @Column(updatable = false)
    private Instant createdAt;

    @Version
    private int version;

    protected AttendanceCorrection() {
    }

    public AttendanceCorrection(Employee employee, LocalDate workDate, Instant requestedCheckIn,
            Instant requestedCheckOut, String reason, Instant now) {
        this.employee = employee;
        this.workDate = workDate;
        this.requestedCheckIn = requestedCheckIn;
        this.requestedCheckOut = requestedCheckOut;
        this.reason = reason;
        this.createdAt = now;
    }

    public void requirePending() {
        if (status != CorrectionStatus.PENDING) {
            throw new ApiException(ErrorCode.INVALID_TRANSITION,
                    "This correction is already " + status.name().toLowerCase() + ".");
        }
    }

    public void approve(long reviewerUserId, String remarks, Instant now) {
        review(CorrectionStatus.APPROVED, reviewerUserId, remarks, now);
    }

    public void reject(long reviewerUserId, String remarks, Instant now) {
        review(CorrectionStatus.REJECTED, reviewerUserId, remarks, now);
    }

    public void cancel() {
        requirePending();
        status = CorrectionStatus.CANCELLED;
    }

    private void review(CorrectionStatus outcome, long reviewerUserId, String remarks, Instant now) {
        requirePending();
        status = outcome;
        reviewerId = reviewerUserId;
        reviewRemarks = remarks;
        reviewedAt = now;
    }

    public Long getId() { return id; }
    public Employee getEmployee() { return employee; }
    public LocalDate getWorkDate() { return workDate; }
    public Instant getRequestedCheckIn() { return requestedCheckIn; }
    public Instant getRequestedCheckOut() { return requestedCheckOut; }
    public String getReason() { return reason; }
    public CorrectionStatus getStatus() { return status; }
    public String getReviewRemarks() { return reviewRemarks; }
    public Instant getReviewedAt() { return reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public int getVersion() { return version; }
}
