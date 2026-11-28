package com.leavedesk.attendance.record.repo;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.leavedesk.attendance.record.domain.AttendanceRecord;

import jakarta.persistence.LockModeType;

public interface AttendanceRecordRepository
        extends JpaRepository<AttendanceRecord, Long>, JpaSpecificationExecutor<AttendanceRecord> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AttendanceRecord r where r.employee.id = :employeeId and r.workDate = :workDate")
    Optional<AttendanceRecord> findForUpdate(long employeeId, LocalDate workDate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AttendanceRecord r where r.id = :id")
    Optional<AttendanceRecord> findByIdForUpdate(long id);

    @Query("""
            select r from AttendanceRecord r
            where r.employee.id in :employeeIds and r.workDate between :from and :to""")
    List<AttendanceRecord> findForEmployees(Collection<Long> employeeIds, LocalDate from, LocalDate to);

    @Override
    @EntityGraph(attributePaths = {"employee", "employee.department"})
    Page<AttendanceRecord> findAll(Specification<AttendanceRecord> spec, Pageable pageable);
}
