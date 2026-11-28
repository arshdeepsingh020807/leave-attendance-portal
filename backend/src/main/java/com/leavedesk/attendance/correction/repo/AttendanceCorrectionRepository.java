package com.leavedesk.attendance.correction.repo;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.leavedesk.attendance.correction.domain.AttendanceCorrection;
import com.leavedesk.attendance.correction.domain.CorrectionStatus;

import jakarta.persistence.LockModeType;

public interface AttendanceCorrectionRepository extends JpaRepository<AttendanceCorrection, Long> {

    @EntityGraph(attributePaths = {"employee", "employee.department"})
    Page<AttendanceCorrection> findByEmployeeId(long employeeId, Pageable pageable);

    /** The review queue: other people's corrections only, so nobody sees their own request as reviewable. */
    @EntityGraph(attributePaths = {"employee", "employee.department"})
    Page<AttendanceCorrection> findByStatusAndEmployeeIdNot(CorrectionStatus status, long employeeId,
            Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AttendanceCorrection c where c.id = :id")
    Optional<AttendanceCorrection> findForUpdate(long id);
}
