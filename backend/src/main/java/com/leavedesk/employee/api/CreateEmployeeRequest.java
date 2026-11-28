package com.leavedesk.employee.api;

import java.time.LocalDate;
import java.util.Set;

import com.leavedesk.employee.EmploymentType;
import com.leavedesk.user.Role;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Leave policy and work schedule fall back to the organisation defaults when omitted. */
public record CreateEmployeeRequest(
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
        Long leavePolicyId,
        Long workScheduleId,
        Set<@NotNull(message = "Choose a valid role.") Role> roles) implements EmployeeFields {
}
