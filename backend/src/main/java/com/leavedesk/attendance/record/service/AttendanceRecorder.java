package com.leavedesk.attendance.record.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.domain.AttendanceRecord;
import com.leavedesk.attendance.record.domain.AttendanceRules;
import com.leavedesk.attendance.record.domain.AttendanceSource;
import com.leavedesk.attendance.record.domain.RecordState;
import com.leavedesk.attendance.record.repo.AttendanceRecordInserter;
import com.leavedesk.attendance.record.repo.AttendanceRecordRepository;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.employee.Employee;

/** Writes complete attendance days for corrections and HR edits, always through {@link AttendanceRules}. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class AttendanceRecorder {

    private final AttendanceRecordInserter inserter;
    private final AttendanceRecordRepository records;
    private final AttendanceFacts facts;
    private final OrgTime time;

    public AttendanceRecorder(AttendanceRecordInserter inserter, AttendanceRecordRepository records,
            AttendanceFacts facts, OrgTime time) {
        this.inserter = inserter;
        this.records = records;
        this.facts = facts;
        this.time = time;
    }

    /** @param before the record as it was, or null when this call created it */
    public record Locked(AttendanceRecord record, RecordState before) {

        public boolean created() {
            return before == null;
        }
    }

    /** Locks the employee's record for the date, first creating an open one when none exists. */
    public Locked lockOrCreate(long employeeId, LocalDate workDate, Instant checkIn, AttendanceSource source) {
        boolean created = inserter.insertIfAbsent(employeeId, workDate, checkIn, false, source, time.now());
        AttendanceRecord record = records.findForUpdate(employeeId, workDate).orElseThrow();
        return new Locked(record, created ? null : record.state());
    }

    /** Sets both times, recomputes the day's outcome and returns the stored state (with its new version). */
    public RecordState write(Employee employee, AttendanceRecord record, Instant checkIn, Instant checkOut,
            AttendanceSource source) {
        if (checkOut.isAfter(time.now())) {
            throw ApiException.rule("Attendance times cannot be in the future.");
        }
        record.apply(checkIn, checkOut, AttendanceRules.assess(facts.workDay(employee, record.getWorkDate()),
                checkIn, checkOut), source, time.now());
        records.flush();
        return record.state();
    }

    /** A wall-clock time on a work date, in the organisation's time zone. */
    public Instant at(LocalDate workDate, LocalTime localTime) {
        return ZonedDateTime.of(workDate, localTime, time.zone()).toInstant();
    }
}
