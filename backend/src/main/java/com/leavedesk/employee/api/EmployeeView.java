package com.leavedesk.employee.api;

import java.time.LocalDate;
import java.util.List;

import com.leavedesk.employee.EmployeeStatus;
import com.leavedesk.employee.EmploymentType;
import com.leavedesk.user.Role;

/** An employee record. {@code details} is null (and {@code restricted} true) for viewers without access to it. */
public record EmployeeView(long id, String employeeCode, String firstName, String lastName, String name, String email,
        String designation, NamedRef department, NamedRef manager, LocalDate joiningDate,
        EmploymentType employmentType, EmployeeStatus status, boolean restricted, Details details, int version) {

    public record Details(String phone, LocalDate dateOfBirth, String address, String emergencyContactName,
            String emergencyContactPhone, LocalDate exitDate, NamedRef leavePolicy, NamedRef workSchedule,
            List<Role> roles) {
    }
}
