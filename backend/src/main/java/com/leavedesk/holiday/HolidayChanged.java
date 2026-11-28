package com.leavedesk.holiday;

import java.time.LocalDate;

/**
 * Published synchronously, inside the changing transaction, for every date whose holiday status changed (a holiday
 * added on it, removed from it, or moved to or from it), so leave that covers the date can be re-priced.
 *
 * @param description what changed, in words suitable for a request's history
 */
public record HolidayChanged(LocalDate date, String description) {
}
