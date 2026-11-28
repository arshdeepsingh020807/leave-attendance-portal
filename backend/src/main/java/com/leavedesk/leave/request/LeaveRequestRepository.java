package com.leavedesk.leave.request;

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

import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveStatus;

import jakarta.persistence.LockModeType;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long>,
        JpaSpecificationExecutor<LeaveRequest> {

    /** Locks the row; the workflow re-checks status and version after this returns. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from LeaveRequest r where r.id = :id")
    Optional<LeaveRequest> findForUpdate(long id);

    @EntityGraph(attributePaths = {"employee", "employee.department", "employee.manager", "leaveType"})
    Optional<LeaveRequest> findWithDetailsById(long id);

    @Override
    @EntityGraph(attributePaths = {"employee", "employee.department", "leaveType"})
    Page<LeaveRequest> findAll(Specification<LeaveRequest> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"employee", "employee.department", "employee.manager", "leaveType"})
    List<LeaveRequest> findByIdIn(Collection<Long> ids);

    /** Active leave of the direct reports of the given managers that overlaps the range. */
    @Query("""
            select r from LeaveRequest r join fetch r.employee e
            where e.manager.id in :managerIds and r.status in :statuses and r.startDate <= :to and r.endDate >= :from""")
    List<LeaveRequest> findTeamLeave(Collection<Long> managerIds, Collection<LeaveStatus> statuses, LocalDate from,
            LocalDate to);

    @Query("""
            select r.id from LeaveRequest r
            where r.status in :statuses and r.startDate >= :today and r.startDate <= :date and r.endDate >= :date
            order by r.id""")
    List<Long> findIdsCovering(LocalDate date, LocalDate today, Collection<LeaveStatus> statuses);

    @Query("""
            select r.id from LeaveRequest r
            where r.employee.id = :employeeId and r.status in :statuses order by r.id""")
    List<Long> findIdsByEmployee(long employeeId, Collection<LeaveStatus> statuses);

    /** Active leave of the given employees that overlaps the range, with what calendars and queues display. */
    @Query("""
            select r from LeaveRequest r join fetch r.employee e join fetch e.workSchedule join fetch r.leaveType
            where e.id in :employeeIds and r.status in :statuses and r.startDate <= :to and r.endDate >= :from""")
    List<LeaveRequest> findOverlapping(Collection<Long> employeeIds, Collection<LeaveStatus> statuses,
            LocalDate from, LocalDate to);

    @Query("""
            select r from LeaveRequest r join fetch r.employee e join fetch e.workSchedule join fetch r.leaveType
            where r.status in :statuses and r.startDate <= :to and r.endDate >= :from
              and (:departmentId is null or e.department.id = :departmentId)""")
    List<LeaveRequest> findOverlappingInOrganisation(Collection<LeaveStatus> statuses, LocalDate from, LocalDate to,
            Long departmentId);
}
