package com.leavedesk.attendance.record.repo;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.leavedesk.attendance.record.domain.AttendanceSource;

/**
 * Creates attendance records. The unique (employee, work date) key decides races: of any number of concurrent
 * inserts exactly one stores a row and the others see a row count of 0, without aborting their transactions.
 */
@Repository
public class AttendanceRecordInserter {

    private final JdbcClient jdbc;

    public AttendanceRecordInserter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return true if a new open record was stored, false if the employee already has one for the date */
    public boolean insertIfAbsent(long employeeId, LocalDate workDate, Instant checkIn, boolean late,
            AttendanceSource source, Instant now) {
        return jdbc.sql("""
                        INSERT INTO attendance_record (employee_id, work_date, check_in_at, late, source, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        ON CONFLICT (employee_id, work_date) DO NOTHING""")
                .params(employeeId, workDate, utc(checkIn), late, source.name(), utc(now))
                .update() == 1;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
