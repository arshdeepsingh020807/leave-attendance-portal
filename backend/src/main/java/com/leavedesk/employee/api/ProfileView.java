package com.leavedesk.employee.api;

import java.time.LocalDate;

import com.leavedesk.employee.EmploymentType;

public record ProfileView(long employeeId, String employeeCode, String firstName, String lastName, String email,
        String designation, String department, String managerName, LocalDate joiningDate,
        EmploymentType employmentType, String phone, LocalDate dateOfBirth, String address,
        String emergencyContactName, String emergencyContactPhone, int version) {
}
