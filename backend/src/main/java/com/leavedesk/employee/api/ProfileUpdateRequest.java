package com.leavedesk.employee.api;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The only fields employees may change on their own record (REQ-EMP-03). Blank text clears a field. */
public record ProfileUpdateRequest(
        @Pattern(regexp = PHONE, message = PHONE_MESSAGE) String phone,
        LocalDate dateOfBirth,
        @Size(max = 300, message = "Use no more than 300 characters.") String address,
        @Size(max = 100, message = "Use no more than 100 characters.") String emergencyContactName,
        @Pattern(regexp = PHONE, message = PHONE_MESSAGE) String emergencyContactPhone,
        @NotNull(message = "The record version is missing. Reload and try again.") Integer version) {

    /** Blank, or an optional leading + followed by 7 to 19 digits, spaces, hyphens or brackets. */
    static final String PHONE = "^\\s*$|^\\+?[0-9][0-9 ()-]{5,17}[0-9]$";
    static final String PHONE_MESSAGE = "Enter a valid phone number, such as +91 98765 43210.";
}
