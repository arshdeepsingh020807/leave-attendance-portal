package com.leavedesk.employee.api;

import java.time.LocalDate;

import com.leavedesk.employee.EmployeeStatus;

public record DirectoryEntry(long id, String employeeCode, String name, String email, String designation,
        NamedRef department, NamedRef manager, EmployeeStatus status, LocalDate joiningDate) {
}
