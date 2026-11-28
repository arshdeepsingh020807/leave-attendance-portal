package com.leavedesk.leave.compoff;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface CompOffRepository extends JpaRepository<CompOffRequest, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CompOffRequest c join fetch c.employee e join fetch e.user where c.id = :id")
    Optional<CompOffRequest> findForUpdate(long id);

    @EntityGraph(attributePaths = {"employee", "employee.department"})
    Page<CompOffRequest> findByEmployeeId(long employeeId, Pageable pageable);

    @EntityGraph(attributePaths = {"employee", "employee.department"})
    Page<CompOffRequest> findByStatusAndEmployeeIdNot(CompOffRequest.Status status, long employeeId,
            Pageable pageable);

    @Query("""
            select c.id from CompOffRequest c
            where c.status = com.leavedesk.leave.compoff.CompOffRequest.Status.APPROVED
              and c.expired = false and c.expiresOn < :today order by c.id""")
    List<Long> findIdsToExpire(LocalDate today);
}
