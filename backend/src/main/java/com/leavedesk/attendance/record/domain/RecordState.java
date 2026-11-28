package com.leavedesk.attendance.record.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

/** An immutable copy of an attendance record, used for derivation, responses and audit snapshots. */
public record RecordState(long id, LocalDate workDate, Instant checkIn, Instant checkOut, Integer workedMinutes,
        AttendanceStatus status, boolean late, boolean earlyDeparture, AttendanceSource source, int version) {

    public boolean isOpen() {
        return checkOut == null;
    }

    /** Open records are in progress today and missing a check-out on any earlier date. */
    public DayStatus dayStatus(LocalDate today) {
        if (!isOpen()) {
            return DayStatus.of(status);
        }
        return workDate.isBefore(today) ? DayStatus.MISSING_CHECKOUT : DayStatus.IN_PROGRESS;
    }

    public Map<String, Object> auditData(ZoneId zone) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("workDate", workDate.toString());
        data.put("checkIn", checkIn.atZone(zone).toOffsetDateTime().toString());
        data.put("checkOut", isOpen() ? null : checkOut.atZone(zone).toOffsetDateTime().toString());
        data.put("workedMinutes", workedMinutes);
        data.put("status", status == null ? null : status.name());
        data.put("late", late);
        data.put("earlyDeparture", earlyDeparture);
        data.put("source", source.name());
        return data;
    }
}
