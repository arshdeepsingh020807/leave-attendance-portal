package com.leavedesk.attendance.correction.api;

import java.time.LocalDate;
import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.leavedesk.attendance.record.api.TimePair;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request bodies of the correction workflow. */
public final class CorrectionRequests {

    private CorrectionRequests() {
    }

    public record Submit(
            @NotNull(message = "Enter the date to correct.") LocalDate workDate,
            @NotNull(message = "Enter the check-in time.") @JsonFormat(pattern = "HH:mm") LocalTime checkIn,
            @NotNull(message = "Enter the check-out time.") @JsonFormat(pattern = "HH:mm") LocalTime checkOut,
            @NotBlank(message = "Enter a reason.")
            @Size(min = 5, max = 1000, message = "The reason must be 5 to 1000 characters.") String reason)
            implements TimePair {
    }

    public record Approve(
            @Size(max = 1000, message = "Remarks can be at most 1000 characters.") String remarks,
            @NotNull(message = "The correction version is required.") Integer version) {
    }

    public record Reject(
            @NotBlank(message = "Enter the reason for rejecting.")
            @Size(max = 1000, message = "Remarks can be at most 1000 characters.") String remarks,
            @NotNull(message = "The correction version is required.") Integer version) {
    }
}
