package com.leavedesk.department;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code version} is required when updating and ignored when creating. */
public record DepartmentRequest(
        @NotBlank(message = "Enter a department code.")
        @Pattern(regexp = "^[A-Za-z][A-Za-z0-9]{1,9}$",
                message = "Use 2 to 10 letters or digits, starting with a letter.") String code,
        @NotBlank(message = "Enter a department name.") @Size(max = 80, message = "Use no more than 80 characters.")
        String name,
        @Size(max = 300, message = "Use no more than 300 characters.") String description,
        Long headEmployeeId,
        Integer version) {
}
