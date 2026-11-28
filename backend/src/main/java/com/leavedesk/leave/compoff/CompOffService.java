package com.leavedesk.leave.compoff;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.leave.balance.BalanceStore;
import com.leavedesk.leave.balance.EntitlementService;
import com.leavedesk.leave.balance.LedgerPoster;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.balance.domain.LedgerEntryType;
import com.leavedesk.leave.compoff.CompOffDtos.CompOffResponse;
import com.leavedesk.leave.compoff.CompOffDtos.SubmitRequest;
import com.leavedesk.leave.compoff.CompOffRequest.Status;
import com.leavedesk.leave.type.LeaveType;
import com.leavedesk.leave.type.LeaveTypeRepository;
import com.leavedesk.notification.NotificationService;
import com.leavedesk.notification.NotificationType;

/**
 * Comp-off: employees who worked a closed day on a weekend or holiday ask for compensatory leave; an attendance
 * manager approves it, which credits the comp-off leave type for the approval year. Credits expire after the
 * organisation's validity period; expiry removes what is still unused, never more than is available.
 */
@Service
public class CompOffService {

    private static final BigDecimal FULL_DAY = new BigDecimal("1.0");
    private static final BigDecimal HALF_DAY = new BigDecimal("0.5");
    private static final Map<String, String> SORTABLE = Map.of("workDate", "workDate", "createdAt", "createdAt");

    private final CompOffRepository requests;
    private final EmployeeRepository employees;
    private final LeaveTypeRepository types;
    private final WorkingCalendar calendar;
    private final EntitlementService entitlements;
    private final BalanceStore balances;
    private final LedgerPoster poster;
    private final NotificationService notifications;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final OrgTime time;

    public CompOffService(CompOffRepository requests, EmployeeRepository employees, LeaveTypeRepository types,
            WorkingCalendar calendar, EntitlementService entitlements, BalanceStore balances, LedgerPoster poster,
            NotificationService notifications, AuditService audit, JdbcClient jdbc, OrgTime time) {
        this.requests = requests;
        this.employees = employees;
        this.types = types;
        this.calendar = calendar;
        this.entitlements = entitlements;
        this.balances = balances;
        this.poster = poster;
        this.notifications = notifications;
        this.audit = audit;
        this.jdbc = jdbc;
        this.time = time;
    }

    @Transactional
    public CompOffResponse submit(AuthenticatedUser user, SubmitRequest body) {
        compOffType();
        LocalDate today = time.today();
        LocalDate date = body.workDate();
        int window = jdbc.sql("SELECT correction_window_days FROM org_setting WHERE id = 1").query(Integer.class)
                .single();
        if (date.isAfter(today) || date.isBefore(today.minusDays(window))) {
            throw ApiException.rule("Comp-off can be requested for work between " + today.minusDays(window)
                    + " and today.");
        }
        Employee employee = employees.findWithDetailsById(user.employeeId())
                .orElseThrow(() -> ApiException.notFound("Employee"));
        if (calendar.kindOf(employee.getWorkSchedule(), date) == DayKind.WORKING) {
            throw ApiException.rule("Comp-off is earned only for work on a weekend or a holiday.");
        }
        WorkedDay worked = jdbc.sql("""
                        SELECT id, worked_minutes FROM attendance_record
                        WHERE employee_id = ? AND work_date = ? AND check_out_at IS NOT NULL""")
                .params(employee.getId(), date)
                .query((rs, n) -> new WorkedDay(rs.getLong("id"), rs.getInt("worked_minutes")))
                .optional()
                .orElseThrow(() -> ApiException.rule("There is no completed attendance record for " + date + "."));
        BigDecimal days = worked.minutes() >= employee.getWorkSchedule().getFullDayMinutes() ? FULL_DAY
                : worked.minutes() >= employee.getWorkSchedule().getHalfDayMinutes() ? HALF_DAY : null;
        if (days == null) {
            throw ApiException.rule("You worked " + worked.minutes() + " minutes on " + date + "; at least "
                    + employee.getWorkSchedule().getHalfDayMinutes() + " are needed for half a day of comp-off.");
        }
        CompOffRequest request = requests.saveAndFlush(new CompOffRequest(employee, worked.id(), date, days,
                body.reason().trim(), time.now()));
        audit.record(AuditCategory.LEAVE, "COMP_OFF_SUBMITTED", "CompOffRequest", request.getId(),
                "Comp-off of " + days + " days requested for work on " + date, null, Map.of("days", days));
        for (long reviewer : reviewers(user.userId())) {
            notifications.notify(reviewer, NotificationType.COMP_OFF_SUBMITTED, "Comp-off request to review",
                    employee.getFullName() + " asked for " + days + " days of comp-off for work on " + date + ".",
                    "/attendance/comp-off", "comp-off:" + request.getId() + ":SUBMIT:" + reviewer);
        }
        return CompOffResponse.of(request);
    }

    @Transactional(readOnly = true)
    public PageResponse<CompOffResponse> mine(AuthenticatedUser user, PageQuery page) {
        return PageResponse.of(requests.findByEmployeeId(user.employeeId(),
                page.toPageable(SORTABLE, Sort.by(Sort.Order.desc("workDate")))), CompOffResponse::of);
    }

    @Transactional(readOnly = true)
    public PageResponse<CompOffResponse> queue(AuthenticatedUser user, PageQuery page) {
        return PageResponse.of(requests.findByStatusAndEmployeeIdNot(Status.PENDING, user.employeeId(),
                page.toPageable(SORTABLE, Sort.by(Sort.Order.asc("createdAt")))), CompOffResponse::of);
    }

    @Transactional
    public CompOffResponse approve(AuthenticatedUser user, long id, int version, String remarks) {
        CompOffRequest request = lockForReview(user, id, version);
        LocalDate today = time.today();
        int validity = jdbc.sql("SELECT comp_off_validity_days FROM org_setting WHERE id = 1").query(Integer.class)
                .single();
        LocalDate expiry = request.getWorkDate().plusDays(validity);
        Balance balance = entitlements.lockFor(request.getEmployee().getId(), compOffType(), today.getYear());
        poster.post(balance, LedgerEntryType.COMP_OFF_CREDIT, request.getDays(), null, user.userId(),
                "Comp-off for work on " + request.getWorkDate() + ", valid until " + expiry,
                "comp-off:" + id + ":credit");
        return decide(request, Status.APPROVED, user, blankToNull(remarks), expiry);
    }

    @Transactional
    public CompOffResponse reject(AuthenticatedUser user, long id, int version, String remarks) {
        if (remarks == null || remarks.isBlank() || remarks.trim().length() < 3) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Enter the reason for rejecting (3 to 1000 "
                    + "characters).");
        }
        return decide(lockForReview(user, id, version), Status.REJECTED, user, remarks.trim(), null);
    }

    @Transactional
    public CompOffResponse cancel(AuthenticatedUser user, long id, int version) {
        CompOffRequest request = requests.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Comp-off"));
        if (request.getEmployee().getId() != user.employeeId()) {
            throw ApiException.forbidden();
        }
        requirePending(request, version);
        request.cancel();
        requests.saveAndFlush(request);
        audit.record(AuditCategory.LEAVE, "COMP_OFF_CANCELLED", "CompOffRequest", id,
                "Comp-off request for " + request.getWorkDate() + " withdrawn");
        return CompOffResponse.of(request);
    }

    /**
     * Expires approved credits whose validity has passed. Removes the smaller of the credited days and what is
     * still available, then marks the credit expired; safe to run repeatedly.
     *
     * @return the number of credits expired
     */
    @Transactional
    public int expireCredits() {
        List<Long> due = requests.findIdsToExpire(time.today());
        for (long id : due) {
            CompOffRequest request = requests.findForUpdate(id).orElseThrow();
            if (request.isExpired()) {
                continue;
            }
            Long balanceId = jdbc.sql("SELECT balance_id FROM leave_ledger WHERE idempotency_key = ?")
                    .param("comp-off:" + id + ":credit").query(Long.class).single();
            Balance balance = balances.lock(balanceId);
            BigDecimal amount = request.getDays().min(balance.available());
            if (amount.signum() > 0) {
                poster.post(balance, LedgerEntryType.EXPIRY, amount, null, null,
                        "Comp-off for work on " + request.getWorkDate() + " expired", "comp-off:" + id + ":expiry");
                long userId = request.getEmployee().getUser().getId();
                notifications.notify(userId, NotificationType.COMP_OFF_EXPIRED, "Comp-off expired",
                        amount + " days of comp-off earned on " + request.getWorkDate() + " expired unused.",
                        "/leave/balances", "comp-off:" + id + ":EXPIRY:" + userId);
            }
            request.markExpired();
            requests.saveAndFlush(request);
        }
        return due.size();
    }

    private CompOffResponse decide(CompOffRequest request, Status decision, AuthenticatedUser user, String remarks,
            LocalDate expiry) {
        request.review(decision, user.userId(), remarks, time.now(), expiry);
        requests.saveAndFlush(request);
        audit.record(AuditCategory.LEAVE, "COMP_OFF_" + decision.name(), "CompOffRequest", request.getId(),
                "Comp-off for " + request.getWorkDate() + " " + decision.name().toLowerCase(Locale.ROOT),
                Map.of("status", Status.PENDING.name()), Map.of("status", decision.name()));
        long applicant = request.getEmployee().getUser().getId();
        String outcome = decision == Status.APPROVED
                ? "approved; " + request.getDays() + " days were credited, valid until " + expiry + "."
                : "rejected: " + remarks;
        notifications.notify(applicant, NotificationType.COMP_OFF_REVIEWED, "Comp-off request reviewed",
                "Your comp-off request for work on " + request.getWorkDate() + " was " + outcome,
                "/attendance/comp-off", "comp-off:" + request.getId() + ":" + decision.name() + ":" + applicant);
        return CompOffResponse.of(request);
    }

    private CompOffRequest lockForReview(AuthenticatedUser user, long id, int version) {
        CompOffRequest request = requests.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Comp-off"));
        if (request.getEmployee().getId() == user.employeeId()) {
            throw new ApiException(ErrorCode.SELF_APPROVAL);
        }
        requirePending(request, version);
        return request;
    }

    private static void requirePending(CompOffRequest request, int version) {
        if (request.getVersion() != version) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        if (request.getStatus() != Status.PENDING) {
            throw new ApiException(ErrorCode.INVALID_TRANSITION, "This comp-off request is already "
                    + request.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
    }

    private LeaveType compOffType() {
        return types.findByCompOffTrue().filter(LeaveType::isActive)
                .orElseThrow(() -> ApiException.rule("Comp-off is not offered by the organisation."));
    }

    private List<Long> reviewers(long applicantUserId) {
        return jdbc.sql("""
                        SELECT DISTINCT u.id FROM app_user u
                        JOIN employee e ON e.user_id = u.id AND e.status = 'ACTIVE'
                        JOIN user_role ur ON ur.user_id = u.id
                        JOIN role_permission rp ON rp.role_code = ur.role_code
                        WHERE u.active AND rp.permission_code = 'ATTENDANCE_MANAGE' AND u.id <> ? ORDER BY u.id""")
                .param(applicantUserId).query(Long.class).list();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record WorkedDay(long id, int minutes) {
    }
}
