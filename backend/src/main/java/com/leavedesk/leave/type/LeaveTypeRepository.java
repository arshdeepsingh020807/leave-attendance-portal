package com.leavedesk.leave.type;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveTypeRepository extends JpaRepository<LeaveType, Long> {

    List<LeaveType> findAllByOrderBySortOrderAscNameAsc();

    List<LeaveType> findByActiveTrueOrderBySortOrderAscNameAsc();

    Optional<LeaveType> findByCompOffTrue();

    boolean existsByCode(String code);

    boolean existsByNameIgnoreCase(String name);
}
