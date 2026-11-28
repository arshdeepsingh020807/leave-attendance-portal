package com.leavedesk.attendance.correction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

@Tag("REQ-ATT-07")
class AttendanceCorrectionTest {

    private static final Instant NOW = Instant.parse("2026-11-25T06:00:00Z");

    private static AttendanceCorrection pending() {
        return new AttendanceCorrection(null, LocalDate.of(2026, 11, 20), Instant.parse("2026-11-20T04:00:00Z"),
                Instant.parse("2026-11-20T13:00:00Z"), "Forgot to check out", NOW.minusSeconds(3600));
    }

    @Test
    void approvalRecordsTheReviewer() {
        AttendanceCorrection correction = pending();
        correction.approve(9, "Verified with the gate log", NOW);
        assertThat(correction.getStatus()).isEqualTo(CorrectionStatus.APPROVED);
        assertThat(correction.getReviewRemarks()).isEqualTo("Verified with the gate log");
        assertThat(correction.getReviewedAt()).isEqualTo(NOW);
        assertThat(correction.getReason()).isEqualTo("Forgot to check out");
        assertThat(correction.getCreatedAt()).isEqualTo(NOW.minusSeconds(3600));
    }

    @Test
    void rejectionRecordsTheRemarks() {
        AttendanceCorrection correction = pending();
        correction.reject(9, "No evidence", NOW);
        assertThat(correction.getStatus()).isEqualTo(CorrectionStatus.REJECTED);
        assertThat(correction.getReviewRemarks()).isEqualTo("No evidence");
    }

    @Test
    void cancellationLeavesNoReview() {
        AttendanceCorrection correction = pending();
        correction.cancel();
        assertThat(correction.getStatus()).isEqualTo(CorrectionStatus.CANCELLED);
        assertThat(correction.getReviewedAt()).isNull();
    }

    @Test
    @Tag("REQ-RBAC-04")
    void onlyPendingCorrectionsCanChange() {
        AttendanceCorrection correction = pending();
        correction.approve(9, null, NOW);
        assertThatThrownBy(() -> correction.reject(9, "Too late", NOW))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_TRANSITION))
                .hasMessage("This correction is already approved.");
        assertThatThrownBy(correction::cancel).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> correction.approve(9, null, NOW)).isInstanceOf(ApiException.class);
        assertThat(correction.getStatus()).isEqualTo(CorrectionStatus.APPROVED);
        AttendanceCorrection cancelled = pending();
        cancelled.cancel();
        assertThatThrownBy(cancelled::requirePending).hasMessage("This correction is already cancelled.");
    }
}
