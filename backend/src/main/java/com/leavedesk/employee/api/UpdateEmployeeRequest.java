package com.leavedesk.employee.api;

import java.time.LocalDate;

import com.leavedesk.employee.EmploymentType;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateEmployeeRequest(
        @NotBlank(message = "Enter an email.") @Email(message = "Enter a valid email.")
        @Size(max = 254, message = "Use no more than 254 characters.") String email,
        @NotBlank(message = "Enter an employee ID.")
        @Pattern(regexp = "^[A-Za-z0-9-]{3,20}$", message = "Use 3 to 20 letters, digits or hyphens.")
        String employeeCode,
        @NotBlank(message = "Enter a first name.") @Size(max = 60, message = "Use no more than 60 characters.")
        String firstName,
        @NotBlank(message = "Enter a last name.") @Size(max = 60, message = "Use no more than 60 characters.")
        String lastName,
        @NotBlank(message = "Enter a designation.") @Size(max = 80, message = "Use no more than 80 characters.")
        String designation,
        @NotNull(message = "Choose a department.") Long departmentId,
        Long managerId,
        @NotNull(message = "Enter a joining date.") LocalDate joiningDate,
        @NotNull(message = "Choose an employment type.") EmploymentType employmentType,
        @NotNull(message = "Choose a leave policy.") Long leavePolicyId,
        @NotNull(message = "Choose a work schedule.") Long workScheduleId,
        @NotNull(message = "The record version is missing. Reload and try again.") Integer version)
        implements EmployeeFields {
}
