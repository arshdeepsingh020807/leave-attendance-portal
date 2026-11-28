package com.leavedesk.attendance.record.domain;

import java.time.Instant;
import java.time.LocalDate;

import com.leavedesk.attendance.record.domain.AttendanceRules.Assessment;
import com.leavedesk.employee.Employee;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * One employee's attendance on one work date. Rows are only created by a check-in, an approved correction or an HR
 * entry, always through {@code INSERT … ON CONFLICT DO NOTHING}, so this entity has no public constructor.
 */
@Entity
@Table(name = "attendance_record")
public class AttendanceRecord {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", updatable = false)
    private Employee employee;

    @Column(updatable = false)
    private LocalDate workDate;

    @Column(name = "check_in_at")
    private Instant checkIn;

    @Column(name = "check_out_at")
    private Instant checkOut;

    private Integer workedMinutes;

    @Enumerated(EnumType.STRING)
    private AttendanceStatus status;

    private boolean late;
    private boolean earlyDeparture;

    @Enumerated(EnumType.STRING)
    private AttendanceSource source;

    private Instant updatedAt;

    @Version
    private int version;

    protected AttendanceRecord() {
    }

    /** Closes (or rewrites) the day with the outcome computed by {@link AttendanceRules}. */
    public void apply(Instant checkIn, Instant checkOut, Assessment assessment, AttendanceSource source,
            Instant now) {
        this.checkIn = checkIn;
        this.checkOut = checkOut;
        this.workedMinutes = assessment.workedMinutes();
        this.status = assessment.status();
        this.late = assessment.late();
        this.earlyDeparture = assessment.earlyDeparture();
        this.source = source;
        this.updatedAt = now;
    }

    public RecordState state() {
        return new RecordState(id, workDate, checkIn, checkOut, workedMinutes, status, late, earlyDeparture, source,
                version);
    }

    public Long getId() { return id; }
    public Employee getEmployee() { return employee; }
    public LocalDate getWorkDate() { return workDate; }
    public Instant getCheckIn() { return checkIn; }
    public Instant getCheckOut() { return checkOut; }
    public int getVersion() { return version; }
}
