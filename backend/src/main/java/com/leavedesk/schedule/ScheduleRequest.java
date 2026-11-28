package com.leavedesk.schedule;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Set;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code version} is required when updating and ignored when creating. */
public record ScheduleRequest(
        @NotBlank(message = "Enter a schedule name.") @Size(max = 80, message = "Use no more than 80 characters.")
        String name,
        @NotNull(message = "Enter a start time.") LocalTime startTime,
        @NotNull(message = "Enter an end time.") LocalTime endTime,
        @NotNull(message = "Enter the grace period.") @Min(value = 0, message = "Enter 0 to 120 minutes.")
        @Max(value = 120, message = "Enter 0 to 120 minutes.") Integer graceMinutes,
        @NotNull(message = "Enter the half-day minimum.") @Min(value = 1, message = "Enter at least 1 minute.")
        @Max(value = 1440, message = "Enter no more than 1440 minutes.") Integer halfDayMinutes,
        @NotNull(message = "Enter the full-day minimum.") @Min(value = 1, message = "Enter at least 1 minute.")
        @Max(value = 1440, message = "Enter no more than 1440 minutes.") Integer fullDayMinutes,
        @NotEmpty(message = "Choose at least one working day.")
        Set<@NotNull(message = "Choose a valid day.") DayOfWeek> workingDays,
        Boolean isDefault,
        Integer version) {

    /** Omitting isDefault means "not the default". */
    boolean wantsDefault() {
        return Boolean.TRUE.equals(isDefault);
    }
}
