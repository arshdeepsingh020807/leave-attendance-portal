package com.leavedesk.holiday;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the holiday API. */
public final class HolidayDtos {

    private HolidayDtos() {
    }

    public record HolidayRequest(
            @NotNull(message = "Enter the date.") LocalDate date,
            @NotBlank(message = "Enter a name.") @Size(max = 80, message = "Use at most 80 characters.") String name,
            @NotNull(message = "Choose public or organisational.") HolidayType type,
            @Size(max = 300, message = "Use at most 300 characters.") String description,
            Integer version) {
    }

    public record HolidayResponse(long id, LocalDate date, String name, HolidayType type, String description,
            int version) {

        static HolidayResponse of(Holiday holiday) {
            return new HolidayResponse(holiday.getId(), holiday.getDate(), holiday.getName(), holiday.getType(),
                    holiday.getDescription(), holiday.getVersion());
        }
    }
}
