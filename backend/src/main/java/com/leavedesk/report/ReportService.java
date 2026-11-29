package com.leavedesk.report;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.service.AttendanceHistoryService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.report.ReportResult.Content;
import com.leavedesk.report.ReportResult.Filter;
import com.leavedesk.report.ReportResult.Organisation;
import com.leavedesk.settings.SettingsService;
import com.leavedesk.settings.SettingsService.SettingsView;

/** Validates a report request, applies the caller's scope and builds the format-independent result. */
@Service
public class ReportService {

    private final ReportAccess access;
    private final AttendanceReports attendance;
    private final LeaveReports leave;
    private final SettingsService settings;
    private final OrgTime time;

    public ReportService(ReportAccess access, AttendanceReports attendance, LeaveReports leave,
            SettingsService settings, OrgTime time) {
        this.access = access;
        this.attendance = attendance;
        this.leave = leave;
        this.settings = settings;
        this.time = time;
    }

    /** The raw request parameters; every one is optional. */
    public record Criteria(LocalDate from, LocalDate to, YearMonth month, Integer year, Long employeeId,
            Long departmentId, Long leaveTypeId, String status) {
    }

    @Transactional(readOnly = true)
    public ReportResult generate(AuthenticatedUser user, ReportType type, Criteria criteria) {
        requireApplicableFilters(type, criteria);
        LocalDate[] period = period(type, criteria);
        ReportScope scope = access.scope(user, type);
        Long employeeId = type == ReportType.EMPLOYEE_ATTENDANCE && criteria.employeeId() == null
                ? Long.valueOf(user.employeeId()) : criteria.employeeId();
        ReportAccess.Names names = access.check(scope, employeeId, criteria.departmentId(), criteria.leaveTypeId());
        ReportQuery query = new ReportQuery(type, period[0], period[1], scope, employeeId, criteria.departmentId(),
                criteria.leaveTypeId(), criteria.status());
        Content content = switch (type) {
            case LEAVE_UTILISATION, LEAVE_BALANCES, APPROVAL_HISTORY -> leave.build(query);
            default -> attendance.build(query);
        };
        SettingsView organisation = settings.get();
        return new ReportResult(type, query.from(), query.to(), type.title(),
                new Organisation(organisation.name(), organisation.address()),
                time.now().atZone(time.zone()).toOffsetDateTime(), user.displayName(), filters(query, names),
                content.summary(), content.columns(), content.rows());
    }

    private static void requireApplicableFilters(ReportType type, Criteria criteria) {
        boolean period = criteria.from() != null || criteria.to() != null || criteria.month() != null;
        reject(period && !type.accepts(ReportType.Filter.PERIOD), "dates");
        reject(criteria.year() != null && !type.accepts(ReportType.Filter.YEAR), "year");
        reject(criteria.employeeId() != null && !type.accepts(ReportType.Filter.EMPLOYEE), "employee");
        reject(criteria.departmentId() != null && !type.accepts(ReportType.Filter.DEPARTMENT), "department");
        reject(criteria.leaveTypeId() != null && !type.accepts(ReportType.Filter.LEAVE_TYPE), "leave type");
        reject(criteria.status() != null && !type.accepts(ReportType.Filter.STATUS), "status");
        if (criteria.status() != null && !Labels.LEAVE_STATUSES.contains(criteria.status())) {
            throw invalid("Choose a valid leave status.");
        }
    }

    private static void reject(boolean inapplicable, String filter) {
        if (inapplicable) {
            throw invalid("The " + filter + " filter does not apply to this report.");
        }
    }

    /** The inclusive period: a range, a month, a year (balances) or, by default, the current month or year. */
    private LocalDate[] period(ReportType type, Criteria criteria) {
        LocalDate today = time.today();
        if (type.accepts(ReportType.Filter.YEAR)) {
            int year = criteria.year() == null ? today.getYear() : criteria.year();
            if (year < 2000 || year > 2100) {
                throw invalid("Choose a year between 2000 and 2100.");
            }
            return new LocalDate[] {LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)};
        }
        if (criteria.month() != null) {
            if (criteria.from() != null || criteria.to() != null) {
                throw invalid("Choose either a month or a start and end date.");
            }
            return new LocalDate[] {criteria.month().atDay(1), criteria.month().atEndOfMonth()};
        }
        if (criteria.from() == null && criteria.to() == null) {
            YearMonth current = YearMonth.from(today);
            return new LocalDate[] {current.atDay(1), current.atEndOfMonth()};
        }
        if (criteria.from() == null || criteria.to() == null) {
            throw invalid("Choose both a start date and an end date.");
        }
        if (criteria.to().isBefore(criteria.from())
                || ChronoUnit.DAYS.between(criteria.from(), criteria.to()) >= AttendanceHistoryService.MAX_RANGE_DAYS) {
            throw new ApiException(ErrorCode.INVALID_DATE_RANGE);
        }
        return new LocalDate[] {criteria.from(), criteria.to()};
    }

    private static List<Filter> filters(ReportQuery query, ReportAccess.Names names) {
        List<Filter> filters = new ArrayList<>();
        if (query.type().accepts(ReportType.Filter.YEAR)) {
            filters.add(new Filter("Year", String.valueOf(query.from().getYear())));
        } else {
            filters.add(new Filter("Period", Cells.LONG_DATE.format(query.from()) + " – "
                    + Cells.LONG_DATE.format(query.to())));
        }
        filters.add(new Filter("Employees", query.scope().kind().label()));
        add(filters, "Employee", names.employee());
        add(filters, "Department", names.department());
        add(filters, "Leave type", names.leaveType());
        add(filters, "Status", Labels.leaveStatus(query.status()));
        return filters;
    }

    private static void add(List<Filter> filters, String label, String value) {
        if (value != null) {
            filters.add(new Filter(label, value));
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, message);
    }
}
