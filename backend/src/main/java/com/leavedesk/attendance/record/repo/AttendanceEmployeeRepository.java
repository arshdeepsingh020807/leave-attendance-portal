package com.leavedesk.attendance.record.repo;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.leavedesk.employee.Employee;

/** Employee lookups shaped for attendance: the work schedule and department are always fetched with the row. */
public interface AttendanceEmployeeRepository extends Repository<Employee, Long> {

    @Query("select e from Employee e join fetch e.workSchedule join fetch e.department where e.id = :id")
    Optional<Employee> findWithSchedule(long id);

    @Query("""
            select e from Employee e join fetch e.workSchedule
            where e.manager.id = :managerId and e.status = com.leavedesk.employee.EmployeeStatus.ACTIVE
            order by e.firstName, e.lastName, e.id""")
    List<Employee> findActiveReports(long managerId);

    @Query("""
            select e from Employee e join fetch e.workSchedule
            where e.department.id = :departmentId and e.status = com.leavedesk.employee.EmployeeStatus.ACTIVE
            order by e.firstName, e.lastName, e.id""")
    List<Employee> findActiveInDepartment(long departmentId);
}
