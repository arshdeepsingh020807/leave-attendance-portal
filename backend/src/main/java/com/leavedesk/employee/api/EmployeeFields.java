package com.leavedesk.employee.api;

import java.time.LocalDate;

import com.leavedesk.employee.EmploymentType;

/** The HR fields shared by the create and update requests. */
public interface EmployeeFields {

    String email();

    String employeeCode();

    String firstName();

    String lastName();

    String designation();

    Long departmentId();

    Long managerId();

    LocalDate joiningDate();

    EmploymentType employmentType();

    Long leavePolicyId();

    Long workScheduleId();
}
