package com.leavedesk.leave.compoff;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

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

/** A request to earn compensatory leave for work on a weekend or holiday. */
@Entity
@Table(name = "comp_off_request")
public class CompOffRequest {

    public enum Status { PENDING, APPROVED, REJECTED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @Column(name = "attendance_record_id")
    private Long attendanceRecordId;

    private LocalDate workDate;
    private BigDecimal days;
    private String reason;

    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;

    @Column(name = "reviewer_id")
    private Long reviewerUserId;

    private String reviewRemarks;
    private Instant reviewedAt;
    private LocalDate expiresOn;
    private boolean expired;
    private Instant createdAt;

    @Version
    private int version;

    protected CompOffRequest() {
    }

    public CompOffRequest(Employee employee, long attendanceRecordId, LocalDate workDate, BigDecimal days,
            String reason, Instant createdAt) {
        this.employee = employee;
        this.attendanceRecordId = attendanceRecordId;
        this.workDate = workDate;
        this.days = days;
        this.reason = reason;
        this.createdAt = createdAt;
    }

    void review(Status decision, long reviewer, String remarks, Instant at, LocalDate expiry) {
        status = decision;
        reviewerUserId = reviewer;
        reviewRemarks = remarks;
        reviewedAt = at;
        expiresOn = expiry;
    }

    void cancel() {
        status = Status.CANCELLED;
    }

    void markExpired() {
        expired = true;
    }

    public Long getId() { return id; }
    public Employee getEmployee() { return employee; }
    public LocalDate getWorkDate() { return workDate; }
    public BigDecimal getDays() { return days; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public Long getReviewerUserId() { return reviewerUserId; }
    public String getReviewRemarks() { return reviewRemarks; }
    public Instant getReviewedAt() { return reviewedAt; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public boolean isExpired() { return expired; }
    public Instant getCreatedAt() { return createdAt; }
    public int getVersion() { return version; }
}
