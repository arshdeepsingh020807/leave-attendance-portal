package com.leavedesk.leave.request.domain;

import static com.leavedesk.leave.request.domain.LeaveStatus.APPROVED;
import static com.leavedesk.leave.request.domain.LeaveStatus.CANCELLED;
import static com.leavedesk.leave.request.domain.LeaveStatus.PENDING_HR;
import static com.leavedesk.leave.request.domain.LeaveStatus.PENDING_MANAGER;
import static com.leavedesk.leave.request.domain.LeaveStatus.REJECTED_BY_HR;
import static com.leavedesk.leave.request.domain.LeaveStatus.REJECTED_BY_MANAGER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

@Tag("REQ-WF-01")
@Tag("REQ-WF-05")
class LeaveTransitionsTest {

    /** The complete table of valid transitions; every other action × status pair must be rejected. */
    private static final Map<LeaveAction, Map<LeaveStatus, LeaveStatus>> VALID = Map.of(
            LeaveAction.MANAGER_APPROVE, Map.of(PENDING_MANAGER, PENDING_HR),
            LeaveAction.MANAGER_REJECT, Map.of(PENDING_MANAGER, REJECTED_BY_MANAGER),
            LeaveAction.HR_APPROVE, Map.of(PENDING_HR, APPROVED),
            LeaveAction.HR_REJECT, Map.of(PENDING_HR, REJECTED_BY_HR),
            LeaveAction.CANCEL, Map.of(PENDING_MANAGER, CANCELLED, PENDING_HR, CANCELLED, APPROVED, CANCELLED),
            LeaveAction.CURTAIL, Map.of(APPROVED, APPROVED),
            LeaveAction.REQUOTE, Map.of(PENDING_MANAGER, PENDING_MANAGER, PENDING_HR, PENDING_HR,
                    APPROVED, APPROVED));

    static Stream<Arguments> validPairs() {
        List<Arguments> pairs = new ArrayList<>();
        VALID.forEach((action, row) -> row.forEach((from, to) -> pairs.add(Arguments.of(action, from, to))));
        return pairs.stream();
    }

    static Stream<Arguments> invalidPairs() {
        List<Arguments> pairs = new ArrayList<>();
        for (LeaveAction action : LeaveAction.values()) {
            for (LeaveStatus from : LeaveStatus.values()) {
                if (!VALID.getOrDefault(action, Map.of()).containsKey(from)) {
                    pairs.add(Arguments.of(action, from));
                }
            }
        }
        return pairs.stream();
    }

    @ParameterizedTest(name = "{0} from {1} -> {2}")
    @MethodSource("validPairs")
    void validTransitionsLeadToTheExpectedStatus(LeaveAction action, LeaveStatus from, LeaveStatus to) {
        assertThat(LeaveTransitions.allowed(action, from)).isTrue();
        assertThat(LeaveTransitions.next(action, from)).isEqualTo(to);
    }

    @ParameterizedTest(name = "{0} from {1} is invalid")
    @MethodSource("invalidPairs")
    void everyOtherPairIsAnInvalidTransition(LeaveAction action, LeaveStatus from) {
        assertThat(LeaveTransitions.allowed(action, from)).isFalse();
        assertThatThrownBy(() -> LeaveTransitions.next(action, from))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.code()).isEqualTo(ErrorCode.INVALID_TRANSITION);
                    assertThat(ex.getMessage()).contains(from.label());
                });
    }

    @Test
    void theTableCoversEveryPairExactlyOnce() {
        assertThat(validPairs().count() + invalidPairs().count())
                .isEqualTo((long) LeaveAction.values().length * LeaveStatus.values().length);
        assertThat(invalidPairs().filter(pair -> pair.get()[0] == LeaveAction.SUBMIT).count())
                .isEqualTo(LeaveStatus.values().length);
    }

    @Test
    void newRequestsStartAwaitingTheirManager() {
        assertThat(LeaveTransitions.initial()).isEqualTo(PENDING_MANAGER);
    }

    @Test
    void invalidTransitionsExplainTheCurrentStatus() {
        assertThatThrownBy(() -> LeaveTransitions.next(LeaveAction.HR_APPROVE, PENDING_MANAGER))
                .hasMessage("This action is not allowed because the request is awaiting manager review.");
        assertThat(Stream.of(LeaveStatus.values()).map(LeaveStatus::label)).containsExactly(
                "awaiting manager review", "awaiting HR review", "approved", "rejected by the manager",
                "rejected by HR", "cancelled");
    }

    @Test
    void activeAndPendingStatuses() {
        assertThat(LeaveStatus.ACTIVE).containsExactlyInAnyOrder(PENDING_MANAGER, PENDING_HR, APPROVED);
        assertThat(Stream.of(LeaveStatus.values()).filter(LeaveStatus::isPending))
                .containsExactly(PENDING_MANAGER, PENDING_HR);
    }

    @Test
    void historyNamesAndReviewerActions() {
        assertThat(LeaveAction.MANAGER_APPROVE.recordedAs()).isEqualTo("APPROVE");
        assertThat(LeaveAction.HR_REJECT.recordedAs()).isEqualTo("REJECT");
        assertThat(LeaveAction.REQUOTE.recordedAs()).isEqualTo("REQUOTE");
        assertThat(ActingRole.MANAGER.approveAction()).isEqualTo(LeaveAction.MANAGER_APPROVE);
        assertThat(ActingRole.MANAGER.rejectAction()).isEqualTo(LeaveAction.MANAGER_REJECT);
        assertThat(ActingRole.HR.approveAction()).isEqualTo(LeaveAction.HR_APPROVE);
        assertThat(ActingRole.ADMIN_AS_HR.rejectAction()).isEqualTo(LeaveAction.HR_REJECT);
        assertThat(LeaveSession.FULL_DAY.isHalfDay()).isFalse();
        assertThat(LeaveSession.SECOND_HALF.isHalfDay()).isTrue();
    }
}
