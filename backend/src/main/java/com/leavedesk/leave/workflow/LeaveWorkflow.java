package com.leavedesk.leave.workflow;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.CurrentUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.leave.balance.EntitlementService;
import com.leavedesk.leave.balance.LedgerPoster;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.balance.domain.LedgerEntryType;
import com.leavedesk.leave.request.ApprovalLog;
import com.leavedesk.leave.request.LeaveQuoteService;
import com.leavedesk.leave.request.LeaveQuoteService.Evaluation;
import com.leavedesk.leave.request.LeaveRequestDtos.SubmitRequest;
import com.leavedesk.leave.request.LeaveRequestRepository;
import com.leavedesk.leave.request.ReviewAuthority;
import com.leavedesk.leave.request.domain.ActingRole;
import com.leavedesk.leave.request.domain.LeaveAction;
import com.leavedesk.leave.request.domain.LeaveDuration;
import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveStatus;
import com.leavedesk.leave.request.domain.LeaveTransitions;

/**
 * The only code that changes the status of a leave request. Every action locks the request row first, then the
 * balance row, re-checks status and version after locking, applies exactly one transition from
 * {@link LeaveTransitions}, posts the matching ledger entries, and records history, audit and notifications in
 * the same transaction.
 *
 * <p>Balance effects: submit reserves the days; the final approval releases the reservation and deducts the days;
 * rejection or cancellation of a pending request releases them; cancelling approved leave before it starts and
 * curtailing started leave reverse the deduction.
 */
@Service
public class LeaveWorkflow {

    private final LeaveRequestRepository requests;
    private final LeaveQuoteService quotes;
    private final EntitlementService entitlements;
    private final LedgerPoster poster;
    private final ApprovalLog approvals;
    private final ReviewAuthority authority;
    private final WorkflowNotifier notifier;
    private final WorkingCalendar calendar;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final OrgTime time;

    public LeaveWorkflow(LeaveRequestRepository requests, LeaveQuoteService quotes, EntitlementService entitlements,
            LedgerPoster poster, ApprovalLog approvals, ReviewAuthority authority, WorkflowNotifier notifier,
            WorkingCalendar calendar, AuditService audit, JdbcClient jdbc, OrgTime time) {
        this.requests = requests;
        this.quotes = quotes;
        this.entitlements = entitlements;
        this.poster = poster;
        this.approvals = approvals;
        this.authority = authority;
        this.notifier = notifier;
        this.calendar = calendar;
        this.audit = audit;
        this.jdbc = jdbc;
        this.time = time;
    }

    @Transactional
    public long submit(AuthenticatedUser actor, SubmitRequest body) {
        Evaluation evaluation = quotes.evaluate(actor.employeeId(), body.quote());
        if (!evaluation.problems().isEmpty()) {
            throw evaluation.problems().getFirst().toException();
        }
        BigDecimal days = evaluation.duration().days();
        LeaveRequest request = requests.saveAndFlush(new LeaveRequest(evaluation.employee(), evaluation.type(),
                body.startDate(), body.endDate(), body.quote().sessionOrDefault(), days, body.reason().trim(),
                time.now()));
        poster.post(evaluation.balance(), LedgerEntryType.RESERVE, days, request.getId(), actor.userId(),
                "Reserved for leave request " + request.getId(), null);
        record(request, LeaveAction.SUBMIT, null, actor.userId(), ActingRole.EMPLOYEE, null, null);
        notifier.submitted(request);
        return request.getId();
    }

    @Transactional
    public void approve(AuthenticatedUser actor, long id, int version, String remarks) {
        LeaveRequest request = lock(id);
        ActingRole role = authority.resolve(actor, request);
        requireVersion(request, version);
        LeaveStatus from = request.getStatus();
        LeaveStatus to = LeaveTransitions.next(role.approveAction(), from);
        if (to == LeaveStatus.APPROVED) {
            Balance balance = balanceOf(request);
            balance = poster.post(balance, LedgerEntryType.RELEASE, request.getDays(), request.getId(),
                    actor.userId(), "Reservation released on approval", null).balance();
            poster.post(balance, LedgerEntryType.DEDUCT, request.getDays(), request.getId(), actor.userId(),
                    "Deducted on approval", null);
        }
        request.moveTo(to, time.now());
        record(request, role.approveAction(), from, actor.userId(), role, blankToNull(remarks), null);
        if (to == LeaveStatus.APPROVED) {
            notifier.hrApproved(request);
        } else {
            notifier.managerApproved(request, actor.userId());
        }
    }

    @Transactional
    public void reject(AuthenticatedUser actor, long id, int version, String remarks) {
        LeaveRequest request = lock(id);
        ActingRole role = authority.resolve(actor, request);
        requireVersion(request, version);
        LeaveStatus from = request.getStatus();
        LeaveStatus to = LeaveTransitions.next(role.rejectAction(), from);
        poster.post(balanceOf(request), LedgerEntryType.RELEASE, request.getDays(), request.getId(), actor.userId(),
                "Reservation released on rejection", null);
        request.moveTo(to, time.now());
        record(request, role.rejectAction(), from, actor.userId(), role, remarks.trim(), null);
        notifier.rejected(request, role.rejectAction().name(), remarks.trim());
    }

    @Transactional
    public void cancel(AuthenticatedUser actor, long id, int version, String remarks) {
        LeaveRequest request = lock(id);
        if (actor.employeeId() != request.getEmployee().getId()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Only the employee who applied can cancel this request.");
        }
        requireVersion(request, version);
        LeaveTransitions.next(LeaveAction.CANCEL, request.getStatus());
        if (!request.cancellableOn(time.today())) {
            throw ApiException.rule("Leave that has already started cannot be cancelled. Ask HR to shorten it.");
        }
        LeaveStatus from = cancelLocked(request, actor.userId(), ActingRole.EMPLOYEE, blankToNull(remarks));
        notifier.cancelled(request, from);
    }

    @Transactional
    public void curtail(AuthenticatedUser actor, long id, int version, LocalDate newEndDate, String remarks) {
        LeaveRequest request = lock(id);
        if (actor.employeeId() == request.getEmployee().getId()) {
            throw new ApiException(ErrorCode.SELF_APPROVAL, "You cannot shorten your own leave.");
        }
        requireVersion(request, version);
        LeaveTransitions.next(LeaveAction.CURTAIL, request.getStatus());
        if (!request.curtailableOn(time.today())) {
            throw ApiException.rule("Only full-day leave that has started and runs for more than one day can be "
                    + "shortened. Leave that has not started can be cancelled by the employee.");
        }
        if (newEndDate.isBefore(request.getStartDate()) || !newEndDate.isBefore(request.getEndDate())) {
            throw ApiException.rule("The new end date must be between " + request.getStartDate() + " and the day "
                    + "before " + request.getEndDate() + ".");
        }
        LeaveDuration shortened = durationOf(request, newEndDate);
        if (shortened.isZero()) {
            throw ApiException.rule("The shortened leave must include at least one working day.");
        }
        BigDecimal returned = request.getDays().subtract(shortened.days());
        if (returned.signum() > 0) {
            poster.post(balanceOf(request), LedgerEntryType.REVERSAL, returned, request.getId(), actor.userId(),
                    "Returned after shortening the leave", null);
        }
        Map<String, Object> before = state(request);
        request.reprice(newEndDate, shortened.days(), time.now());
        long historyId = record(request, LeaveAction.CURTAIL, request.getStatus(), actor.userId(), ActingRole.HR,
                remarks.trim(), before);
        notifier.updated(request, "CURTAIL", historyId, "Your " + WorkflowNotifier.describe(request)
                + " was shortened by HR: " + remarks.trim());
    }

    /**
     * Re-prices active requests that include {@code date} and have not started, after a holiday on that date was
     * added, moved or removed. Pending requests move their reservation, approved ones their deduction. A request
     * left with no working day is cancelled. Past requests never change.
     */
    @Transactional
    public void requoteForHoliday(LocalDate date, String change) {
        boolean enabled = jdbc.sql("SELECT recalc_on_holiday_change FROM org_setting WHERE id = 1")
                .query(Boolean.class).single();
        if (!enabled) {
            return;
        }
        LocalDate today = time.today();
        Long actorUserId = CurrentUser.get().map(AuthenticatedUser::userId).orElse(null);
        for (long id : requests.findIdsCovering(date, today, LeaveStatus.ACTIVE)) {
            LeaveRequest request = lock(id);
            if (!LeaveStatus.ACTIVE.contains(request.getStatus()) || request.getStartDate().isBefore(today)) {
                continue;
            }
            LeaveDuration duration = durationOf(request, request.getEndDate());
            BigDecimal difference = duration.days().subtract(request.getDays());
            if (difference.signum() == 0) {
                continue;
            }
            String remarks = change + "; the request now costs " + duration.days() + " days instead of "
                    + request.getDays() + ".";
            if (duration.isZero()) {
                LeaveStatus from = cancelLocked(request, actorUserId, ActingRole.SYSTEM,
                        change + "; no working days remain.");
                notifier.cancelledBySystem(request, from, change + "; no working days remain.");
                continue;
            }
            Balance balance = balanceOf(request);
            if (!balance.covers(difference)) {
                throw new ApiException(ErrorCode.INSUFFICIENT_BALANCE, request.getEmployee().getFullName()
                        + " does not have enough " + request.getLeaveType().getName() + " left for request "
                        + request.getId() + " after this change. Adjust their balance first.");
            }
            boolean pending = request.getStatus().isPending();
            LedgerEntryType entry = difference.signum() > 0
                    ? (pending ? LedgerEntryType.RESERVE : LedgerEntryType.DEDUCT)
                    : (pending ? LedgerEntryType.RELEASE : LedgerEntryType.REVERSAL);
            poster.post(balance, entry, difference.abs(), request.getId(), actorUserId, "Re-quoted: " + change,
                    null);
            Map<String, Object> before = state(request);
            request.reprice(request.getEndDate(), duration.days(), time.now());
            long historyId = record(request, LeaveAction.REQUOTE, request.getStatus(), actorUserId,
                    ActingRole.SYSTEM, remarks, before);
            notifier.updated(request, "REQUOTE", historyId, "Your " + WorkflowNotifier.describe(request)
                    + " was re-calculated: " + remarks);
        }
    }

    /** Withdraws pending requests and future approved leave of a deactivated employee, as the system. */
    @Transactional
    public void cancelForDeactivation(long employeeId) {
        LocalDate today = time.today();
        for (long id : requests.findIdsByEmployee(employeeId, LeaveStatus.ACTIVE)) {
            LeaveRequest request = lock(id);
            if (LeaveStatus.ACTIVE.contains(request.getStatus()) && request.cancellableOn(today)) {
                LeaveStatus from = cancelLocked(request, null, ActingRole.SYSTEM, "Employee deactivated");
                notifier.cancelled(request, from);
            }
        }
    }

    /** Re-sends the manager-stage review request to the employee's new manager. */
    @Transactional
    public void notifyNewManager(long employeeId) {
        for (long id : requests.findIdsByEmployee(employeeId, List.of(LeaveStatus.PENDING_MANAGER))) {
            requests.findById(id).ifPresent(notifier::notifyManagerToReview);
        }
    }

    private LeaveStatus cancelLocked(LeaveRequest request, Long actorUserId, ActingRole role, String remarks) {
        LeaveStatus from = request.getStatus();
        LeaveStatus to = LeaveTransitions.next(LeaveAction.CANCEL, from);
        poster.post(balanceOf(request), from.isPending() ? LedgerEntryType.RELEASE : LedgerEntryType.REVERSAL,
                request.getDays(), request.getId(), actorUserId,
                from.isPending() ? "Reservation released on cancellation" : "Returned on cancellation", null);
        request.moveTo(to, time.now());
        record(request, LeaveAction.CANCEL, from, actorUserId, role, remarks, null);
        return from;
    }

    /** Saves the request and writes its history entry and audit row; {@code before} defaults to the old status. */
    private long record(LeaveRequest request, LeaveAction action, LeaveStatus from, Long actorUserId,
            ActingRole role, String remarks, Map<String, Object> before) {
        requests.saveAndFlush(request);
        long historyId = approvals.record(request.getId(), actorUserId, role, action, from, request.getStatus(),
                remarks);
        Map<String, Object> after = state(request);
        after.put("actingRole", role.name());
        audit.record(AuditCategory.LEAVE, "LEAVE_" + action.name(), "LeaveRequest", request.getId(),
                summary(request, action, role),
                before != null || from == null ? before : Map.of("status", from.name()), after);
        return historyId;
    }

    private static String summary(LeaveRequest request, LeaveAction action, ActingRole role) {
        String who = role == ActingRole.ADMIN_AS_HR ? " (administrator acting as HR)" : "";
        return action.name().toLowerCase(Locale.ROOT).replace('_', ' ') + who + ": "
                + request.getEmployee().getFullName() + "'s " + WorkflowNotifier.describe(request);
    }

    private static Map<String, Object> state(LeaveRequest request) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("status", request.getStatus().name());
        state.put("startDate", request.getStartDate().toString());
        state.put("endDate", request.getEndDate().toString());
        state.put("days", request.getDays());
        return state;
    }

    private LeaveRequest lock(long id) {
        return requests.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Leave request"));
    }

    private Balance balanceOf(LeaveRequest request) {
        return entitlements.lockFor(request.getEmployee().getId(), request.getLeaveType(), request.year());
    }

    private LeaveDuration durationOf(LeaveRequest request, LocalDate end) {
        return LeaveDuration.of(request.getStartDate(), end, request.getSession(),
                request.getEmployee().getWorkSchedule(), calendar.holidaysBetween(request.getStartDate(), end));
    }

    private static void requireVersion(LeaveRequest request, int version) {
        if (request.getVersion() != version) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
