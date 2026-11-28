package com.leavedesk.settings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Ranges match the CHECK constraints on org_setting. */
public record SettingsRequest(
        @NotBlank(message = "Enter the organisation name.") @Size(max = 120, message = "Use no more than 120 characters.")
        String name,
        @Size(max = 300, message = "Use no more than 300 characters.") String address,
        @NotBlank(message = "Choose a time zone.") @Size(max = 64, message = "Choose a valid time zone.")
        String timezone,
        @NotNull(message = "Enter the holiday reminder days.") @Min(value = 0, message = "Enter 0 to 30 days.")
        @Max(value = 30, message = "Enter 0 to 30 days.") Integer holidayReminderDays,
        @NotNull(message = "Enter the correction window.") @Min(value = 1, message = "Enter 1 to 90 days.")
        @Max(value = 90, message = "Enter 1 to 90 days.") Integer correctionWindowDays,
        @NotNull(message = "Enter the comp-off validity.") @Min(value = 1, message = "Enter 1 to 365 days.")
        @Max(value = 365, message = "Enter 1 to 365 days.") Integer compOffValidityDays,
        @NotNull(message = "Choose whether holiday changes recalculate leave.") Boolean recalcOnHolidayChange,
        @NotNull(message = "The record version is missing. Reload and try again.") Integer version) {
}
