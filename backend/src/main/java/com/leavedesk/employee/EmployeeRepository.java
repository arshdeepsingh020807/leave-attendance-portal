package com.leavedesk.employee;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeRepository extends JpaRepository<Employee, Long>, JpaSpecificationExecutor<Employee> {

    @EntityGraph(attributePaths = {"user", "department", "manager", "workSchedule"})
    Optional<Employee> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"workSchedule"})
    Optional<Employee> findByUserId(Long userId);

    boolean existsByEmployeeCode(String employeeCode);

    @Query("select e.id from Employee e where e.manager.id = :managerId")
    List<Long> findDirectReportIds(Long managerId);

    @Query("select count(e) > 0 from Employee e where e.manager.id = :managerId and e.status = com.leavedesk.employee.EmployeeStatus.ACTIVE")
    boolean hasActiveDirectReports(Long managerId);

    @Query("select count(e) > 0 from Employee e where e.id = :employeeId and e.manager.id = :managerId")
    boolean isDirectReport(Long employeeId, Long managerId);
}
