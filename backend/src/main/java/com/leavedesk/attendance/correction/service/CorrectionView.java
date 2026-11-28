package com.leavedesk.attendance.correction.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.leavedesk.attendance.correction.domain.AttendanceCorrection;
import com.leavedesk.attendance.correction.domain.CorrectionStatus;
import com.leavedesk.attendance.record.service.AttendanceViews.EmployeeBrief;

/** A correction request; the requested times are wall-clock times on the work date in the organisation's zone. */
public record CorrectionView(long id, EmployeeBrief employee, LocalDate workDate,
        @JsonFormat(pattern = "HH:mm") LocalTime checkIn, @JsonFormat(pattern = "HH:mm") LocalTime checkOut,
        String reason, CorrectionStatus status, String reviewRemarks, OffsetDateTime reviewedAt,
        OffsetDateTime createdAt, int version) {

    static CorrectionView of(AttendanceCorrection correction, ZoneId zone) {
        return new CorrectionView(correction.getId(), EmployeeBrief.of(correction.getEmployee()),
                correction.getWorkDate(), correction.getRequestedCheckIn().atZone(zone).toLocalTime(),
                correction.getRequestedCheckOut().atZone(zone).toLocalTime(), correction.getReason(),
                correction.getStatus(), correction.getReviewRemarks(),
                correction.getReviewedAt() == null ? null : correction.getReviewedAt().atZone(zone).toOffsetDateTime(),
                correction.getCreatedAt().atZone(zone).toOffsetDateTime(), correction.getVersion());
    }
}
