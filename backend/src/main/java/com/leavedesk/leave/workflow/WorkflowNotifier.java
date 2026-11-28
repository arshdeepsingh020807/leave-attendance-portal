package com.leavedesk.leave.workflow;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.leavedesk.employee.Employee;
import com.leavedesk.leave.request.ApprovalLog;
import com.leavedesk.leave.request.ApproverDirectory;
import com.leavedesk.leave.request.domain.LeaveRequest;
import com.leavedesk.leave.request.domain.LeaveStatus;
import com.leavedesk.notification.NotificationService;
import com.leavedesk.notification.NotificationType;

/**
 * Tells the people involved about each workflow step. Dedupe keys have the form
 * {@code leave:{requestId}:{action}:{userId}}, so a step never notifies the same person twice; repeatable steps
 * (curtail, re-quote) add the history entry id to the action.
 */
@Component
public class WorkflowNotifier {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final NotificationService notifications;
    private final ApproverDirectory directory;
    private final ApprovalLog approvals;

    public WorkflowNotifier(NotificationService notifications, ApproverDirectory directory, ApprovalLog approvals) {
        this.notifications = notifications;
        this.directory = directory;
        this.approvals = approvals;
    }

    void submitted(LeaveRequest request) {
        notifyApplicant(request, "SUBMIT", NotificationType.LEAVE_SUBMITTED, "Leave request submitted",
                "Your " + describe(request) + " is awaiting your manager's review.");
        notifyManagerToReview(request);
    }

    /** Also used when an employee moves to a new manager while a request awaits the manager stage. */
    void notifyManagerToReview(LeaveRequest request) {
        Employee manager = request.getEmployee().getManager();
        if (manager != null) {
            send(manager.getUser().getId(), request, "SUBMIT", NotificationType.LEAVE_AWAITING_REVIEW,
                    "Leave request to review", request.getEmployee().getFullName() + " requested "
                            + describe(request) + ".");
        }
    }

    void managerApproved(LeaveRequest request, long managerUserId) {
        notifyApplicant(request, "MANAGER_APPROVE", NotificationType.LEAVE_APPROVED_BY_MANAGER,
                "Approved by your manager", "Your " + describe(request) + " was approved by your manager and is "
                        + "awaiting HR review.");
        for (long reviewer : directory.hrStageReviewers(applicantUserId(request), managerUserId)) {
            send(reviewer, request, "MANAGER_APPROVE", NotificationType.LEAVE_AWAITING_REVIEW,
                    "Leave request to review", request.getEmployee().getFullName() + "'s " + describe(request)
                            + " was approved by their manager and needs the HR decision.");
        }
    }

    void hrApproved(LeaveRequest request) {
        notifyApplicant(request, "HR_APPROVE", NotificationType.LEAVE_APPROVED, "Leave approved",
                "Your " + describe(request) + " is approved.");
        Employee manager = request.getEmployee().getManager();
        if (manager != null) {
            send(manager.getUser().getId(), request, "HR_APPROVE", NotificationType.LEAVE_APPROVED,
                    "Team leave approved", request.getEmployee().getFullName() + "'s " + describe(request)
                            + " is approved.");
        }
    }

    void rejected(LeaveRequest request, String action, String remarks) {
        notifyApplicant(request, action, NotificationType.LEAVE_REJECTED, "Leave request rejected",
                "Your " + describe(request) + " was rejected: " + remarks);
    }

    /** Tells whoever had the request in front of them that it was withdrawn. */
    void cancelled(LeaveRequest request, LeaveStatus from) {
        String body = request.getEmployee().getFullName() + "'s " + describe(request) + " was cancelled.";
        List<Long> recipients = switch (from) {
            case PENDING_HR -> directory.hrStageReviewers(applicantUserId(request),
                    approvals.managerApproverUserId(request.getId()).orElse(null));
            default -> request.getEmployee().getManager() == null ? List.of()
                    : List.of(request.getEmployee().getManager().getUser().getId());
        };
        recipients.forEach(user -> send(user, request, "CANCEL", NotificationType.LEAVE_CANCELLED,
                "Leave request cancelled", body));
    }

    /** The system cancelled the request; the applicant hears about it as well as the reviewers. */
    void cancelledBySystem(LeaveRequest request, LeaveStatus from, String reason) {
        notifyApplicant(request, "CANCEL", NotificationType.LEAVE_CANCELLED, "Leave request cancelled",
                "Your " + describe(request) + " was cancelled: " + reason);
        cancelled(request, from);
    }

    void updated(LeaveRequest request, String action, long historyId, String body) {
        notifyApplicant(request, action + "-" + historyId, NotificationType.LEAVE_UPDATED, "Leave request updated",
                body);
    }

    private void notifyApplicant(LeaveRequest request, String action, NotificationType type, String title,
            String body) {
        send(applicantUserId(request), request, action, type, title, body);
    }

    private void send(long userId, LeaveRequest request, String action, NotificationType type, String title,
            String body) {
        notifications.notify(userId, type, title, body, "/leave/requests/" + request.getId(),
                "leave:" + request.getId() + ":" + action + ":" + userId);
    }

    private static long applicantUserId(LeaveRequest request) {
        return request.getEmployee().getUser().getId();
    }

    static String describe(LeaveRequest request) {
        String range = request.getStartDate().equals(request.getEndDate())
                ? "on " + DATE.format(request.getStartDate())
                : "from " + DATE.format(request.getStartDate()) + " to " + DATE.format(request.getEndDate());
        BigDecimal days = request.getDays();
        return request.getLeaveType().getName() + " request " + range + " (" + days.stripTrailingZeros().toPlainString()
                + (days.compareTo(BigDecimal.ONE) == 0 ? " day)" : " days)");
    }
}
