package com.leavedesk.attendance.record.api;

import java.time.LocalTime;

import jakarta.validation.constraints.AssertTrue;

/** A request carrying a check-in and check-out time ("HH:mm", organisation time zone) on one work date. */
public interface TimePair {

    LocalTime checkIn();

    LocalTime checkOut();

    @AssertTrue(message = "Check-out must be later than check-in.")
    default boolean isCheckOutAfterCheckIn() {
        return checkIn() == null || checkOut() == null || checkOut().isAfter(checkIn());
    }
}
