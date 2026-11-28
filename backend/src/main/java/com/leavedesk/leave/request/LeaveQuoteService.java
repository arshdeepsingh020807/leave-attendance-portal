package com.leavedesk.leave.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.leave.balance.EntitlementService;
import com.leavedesk.leave.balance.domain.Balance;
import com.leavedesk.leave.request.LeaveRequestDtos.QuoteRequest;
import com.leavedesk.leave.request.LeaveRequestDtos.QuoteResponse;
import com.leavedesk.leave.request.domain.LeaveDuration;
import com.leavedesk.leave.request.domain.LeaveSession;
import com.leavedesk.leave.request.domain.SubmissionRules;
import com.leavedesk.leave.request.domain.SubmissionRules.Facts;
import com.leavedesk.leave.request.domain.SubmissionRules.Problem;
import com.leavedesk.leave.type.LeaveType;
import com.leavedesk.leave.type.LeaveTypeService;

/**
 * Prices a prospective request and checks it against every submission rule. The quote endpoint shows the result;
 * submission uses the same evaluation, so what the quote promises is exactly what submission enforces.
 */
@Service
public class LeaveQuoteService {

    private final LeaveTypeService types;
    private final EmployeeRepository employees;
    private final WorkingCalendar calendar;
    private final EntitlementService entitlements;
    private final JdbcClient jdbc;
    private final OrgTime time;

    public LeaveQuoteService(LeaveTypeService types, EmployeeRepository employees, WorkingCalendar calendar,
            EntitlementService entitlements, JdbcClient jdbc, OrgTime time) {
        this.types = types;
        this.employees = employees;
        this.calendar = calendar;
        this.entitlements = entitlements;
        this.jdbc = jdbc;
        this.time = time;
    }

    /** Everything submission needs: the priced duration, the locked balance and any rule problems. */
    public record Evaluation(Employee employee, LeaveType type, LeaveDuration duration, Balance balance,
            List<Problem> problems) {
    }

    @Transactional
    public QuoteResponse quote(long employeeId, QuoteRequest request) {
        Evaluation evaluation = evaluate(employeeId, request);
        LeaveDuration duration = evaluation.duration();
        Balance balance = evaluation.balance();
        BigDecimal available = balance == null ? null : balance.availableOrNull();
        BigDecimal days = duration == null ? BigDecimal.ZERO.setScale(Balance.SCALE) : duration.days();
        return new QuoteResponse(days, duration == null ? List.of() : duration.workingDates(),
                duration == null ? List.of() : duration.excludedDates(), available,
                available == null ? null : available.subtract(days), evaluation.problems().isEmpty(),
                evaluation.problems());
    }

    /** Evaluates the request; for priceable requests of an active type the balance stays locked until commit. */
    @Transactional
    public Evaluation evaluate(long employeeId, QuoteRequest request) {
        LocalDate start = request.startDate();
        LocalDate end = request.endDate();
        if (start.getYear() < 2000 || end.getYear() > 2100) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Choose dates between the years 2000 and 2100.");
        }
        LeaveSession session = request.sessionOrDefault();
        LeaveType type = types.require(request.leaveTypeId());
        Employee employee = employees.findWithDetailsById(employeeId)
                .orElseThrow(() -> ApiException.notFound("Employee"));
        boolean priceable = SubmissionRules.priceable(start, end, session);
        LeaveDuration duration = priceable
                ? LeaveDuration.of(start, end, session, employee.getWorkSchedule(),
                        calendar.holidaysBetween(start, end))
                : null;
        Balance balance = priceable && type.isActive()
                ? entitlements.lockFor(employeeId, type, start.getYear()) : null;
        List<Problem> problems = SubmissionRules.check(new Facts(type, start, end, session, time.today(), duration,
                employee.isActive(), employee.getManager() != null, overlaps(employeeId, start, end, session),
                balance));
        return new Evaluation(employee, type, duration, balance, problems);
    }

    /** Uses the same half-day-aware ranges as the database's exclusion constraint. */
    private boolean overlaps(long employeeId, LocalDate start, LocalDate end, LeaveSession session) {
        LocalDateTime lower = session == LeaveSession.SECOND_HALF ? start.atTime(LocalTime.NOON)
                : start.atStartOfDay();
        LocalDateTime upper = session == LeaveSession.FIRST_HALF ? start.atTime(LocalTime.NOON)
                : (session == LeaveSession.SECOND_HALF ? start : end).plusDays(1).atStartOfDay();
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM leave_request
                                       WHERE employee_id = ? AND status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED')
                                         AND period && tsrange(?, ?))""")
                .params(employeeId, lower, upper).query(Boolean.class).single();
    }
}
