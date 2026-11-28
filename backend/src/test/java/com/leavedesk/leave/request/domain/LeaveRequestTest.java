package com.leavedesk.leave.request.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class LeaveRequestTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 10);
    private static final Instant SUBMITTED = Instant.parse("2026-06-01T05:00:00Z");
    private static final Instant LATER = Instant.parse("2026-06-02T05:00:00Z");

    private static LeaveRequest request(LocalDate start, LocalDate end, LeaveSession session) {
        return new LeaveRequest(null, null, start, end, session, new BigDecimal("2.00"), "Trip", SUBMITTED);
    }

    @Test
    @Tag("REQ-WF-04")
    void newRequestsAwaitTheManagerAndKeepTheirOriginalEnd() {
        LeaveRequest request = request(TODAY, TODAY.plusDays(1), LeaveSession.FULL_DAY);
        assertThat(request.getStatus()).isEqualTo(LeaveStatus.PENDING_MANAGER);
        assertThat(request.getOriginalEndDate()).isEqualTo(TODAY.plusDays(1));
        assertThat(request.getSubmittedAt()).isEqualTo(SUBMITTED);
        assertThat(request.getDecidedAt()).isNull();
        assertThat(request.year()).isEqualTo(2026);
    }

    @Test
    @Tag("REQ-WF-04")
    void onlyFinalOutcomesSetTheDecisionTime() {
        LeaveRequest request = request(TODAY, TODAY, LeaveSession.FULL_DAY);
        request.moveTo(LeaveStatus.PENDING_HR, LATER);
        assertThat(request.getDecidedAt()).isNull();
        request.moveTo(LeaveStatus.APPROVED, LATER);
        assertThat(request.getDecidedAt()).isEqualTo(LATER);
        request.moveTo(LeaveStatus.APPROVED, LATER.plusSeconds(60));
        assertThat(request.getDecidedAt()).isEqualTo(LATER);
        request.moveTo(LeaveStatus.CANCELLED, LATER.plusSeconds(120));
        assertThat(request.getDecidedAt()).isEqualTo(LATER.plusSeconds(120));
        assertThat(request.getStatus()).isEqualTo(LeaveStatus.CANCELLED);
    }

    @Test
    @Tag("REQ-LV-14")
    void repricingKeepsTheOriginalEnd() {
        LeaveRequest request = request(TODAY, TODAY.plusDays(4), LeaveSession.FULL_DAY);
        request.reprice(TODAY.plusDays(1), new BigDecimal("2.00"), LATER);
        assertThat(request.getEndDate()).isEqualTo(TODAY.plusDays(1));
        assertThat(request.getOriginalEndDate()).isEqualTo(TODAY.plusDays(4));
        assertThat(request.getDays()).isEqualByComparingTo("2");
    }

    @Test
    @Tag("REQ-LV-13")
    void pendingRequestsAreAlwaysCancellableApprovedOnesOnlyBeforeTheyStart() {
        LeaveRequest pastPending = request(TODAY.minusDays(3), TODAY.minusDays(3), LeaveSession.FULL_DAY);
        assertThat(pastPending.cancellableOn(TODAY)).isTrue();
        pastPending.moveTo(LeaveStatus.PENDING_HR, LATER);
        assertThat(pastPending.cancellableOn(TODAY)).isTrue();

        LeaveRequest approved = request(TODAY.plusDays(1), TODAY.plusDays(1), LeaveSession.FULL_DAY);
        approved.moveTo(LeaveStatus.APPROVED, LATER);
        assertThat(approved.cancellableOn(TODAY)).isTrue();
        assertThat(approved.cancellableOn(TODAY.plusDays(1))).isFalse();

        LeaveRequest rejected = request(TODAY.plusDays(1), TODAY.plusDays(1), LeaveSession.FULL_DAY);
        rejected.moveTo(LeaveStatus.REJECTED_BY_MANAGER, LATER);
        assertThat(rejected.cancellableOn(TODAY)).isFalse();
    }

    @Test
    @Tag("REQ-LV-14")
    void onlyStartedApprovedMultiDayFullDayLeaveCanBeCurtailed() {
        LeaveRequest started = request(TODAY.minusDays(1), TODAY.plusDays(1), LeaveSession.FULL_DAY);
        assertThat(started.curtailableOn(TODAY)).isFalse();
        started.moveTo(LeaveStatus.APPROVED, LATER);
        assertThat(started.curtailableOn(TODAY)).isTrue();
        assertThat(started.curtailableOn(TODAY.minusDays(1))).isTrue();
        assertThat(started.curtailableOn(TODAY.minusDays(2))).isFalse();

        LeaveRequest singleDay = request(TODAY, TODAY, LeaveSession.FULL_DAY);
        singleDay.moveTo(LeaveStatus.APPROVED, LATER);
        assertThat(singleDay.curtailableOn(TODAY)).isFalse();

        LeaveRequest halfDay = request(TODAY, TODAY, LeaveSession.FIRST_HALF);
        halfDay.moveTo(LeaveStatus.APPROVED, LATER);
        assertThat(halfDay.curtailableOn(TODAY)).isFalse();
    }
}
