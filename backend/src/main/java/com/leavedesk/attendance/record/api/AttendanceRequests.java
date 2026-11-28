package com.leavedesk.attendance.record.api;

import java.time.LocalDate;
import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request bodies of the HR attendance register. */
public final class AttendanceRequests {

    private AttendanceRequests() {
    }

    public record CreateRecord(
            @NotNull(message = "Choose an employee.") Long employeeId,
            @NotNull(message = "Enter the work date.") LocalDate workDate,
            @NotNull(message = "Enter the check-in time.") @JsonFormat(pattern = "HH:mm") LocalTime checkIn,
            @NotNull(message = "Enter the check-out time.") @JsonFormat(pattern = "HH:mm") LocalTime checkOut,
            @NotBlank(message = "Enter a reason.")
            @Size(min = 5, max = 1000, message = "The reason must be 5 to 1000 characters.") String reason)
            implements TimePair {
    }

    public record UpdateRecord(
            @NotNull(message = "Enter the check-in time.") @JsonFormat(pattern = "HH:mm") LocalTime checkIn,
            @NotNull(message = "Enter the check-out time.") @JsonFormat(pattern = "HH:mm") LocalTime checkOut,
            @NotBlank(message = "Enter a reason.")
            @Size(min = 5, max = 1000, message = "The reason must be 5 to 1000 characters.") String reason,
            @NotNull(message = "The record version is required.") Integer version)
            implements TimePair {
    }
}
