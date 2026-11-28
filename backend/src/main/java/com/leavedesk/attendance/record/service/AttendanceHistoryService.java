package com.leavedesk.attendance.record.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceSummary;
import com.leavedesk.attendance.record.repo.AttendanceEmployeeRepository;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceHistory;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceMonth;
import com.leavedesk.attendance.record.service.AttendanceViews.EmployeeRef;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.employee.Employee;

/**
 * Day-by-day attendance history with derived statuses (absent, leave, weekend, holiday, upcoming, missing
 * check-out). Reading never writes: days without a record are computed, not stored. Shared with reports and
 * dashboards; callers are responsible for authorisation.
 */
@Service
public class AttendanceHistoryService {

    /** Longest range one call may cover, so a request cannot ask for an unbounded history. */
    public static final int MAX_RANGE_DAYS = 366;

    private final AttendanceEmployeeRepository employees;
    private final AttendanceFacts facts;
    private final OrgTime time;

    public AttendanceHistoryService(AttendanceEmployeeRepository employees, AttendanceFacts facts, OrgTime time) {
        this.employees = employees;
        this.facts = facts;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public AttendanceMonth month(long employeeId, YearMonth month) {
        AttendanceHistory history = range(employeeId, month.atDay(1), month.atEndOfMonth());
        return new AttendanceMonth(month.toString(), history.employee(), history.days(), history.summary());
    }

    @Transactional(readOnly = true)
    public AttendanceHistory range(long employeeId, LocalDate from, LocalDate to) {
        requireValidRange(from, to);
        Employee employee = employees.findWithSchedule(employeeId)
                .orElseThrow(() -> ApiException.notFound("Employee"));
        return range(List.of(employee), from, to).getFirst();
    }

    /**
     * Histories for many employees in the order given, in three queries whatever the head count. The employees'
     * work schedules must already be loaded (fetch them with the employees).
     */
    @Transactional(readOnly = true)
    public List<AttendanceHistory> range(List<Employee> people, LocalDate from, LocalDate to) {
        requireValidRange(from, to);
        AttendanceFacts.Range range = facts.load(people.stream().map(Employee::getId).toList(), from, to);
        LocalDate today = time.today();
        ZoneId zone = time.zone();
        List<AttendanceHistory> histories = new ArrayList<>(people.size());
        for (Employee employee : people) {
            List<AttendanceDay> days = from.datesUntil(to.plusDays(1))
                    .map(date -> range.day(employee, date, today, zone)).toList();
            histories.add(new AttendanceHistory(from, to, EmployeeRef.of(employee), days,
                    AttendanceSummary.of(days)));
        }
        return histories;
    }

    private static void requireValidRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The start date must be on or before the end date.");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "A date range can cover at most " + MAX_RANGE_DAYS + " days.");
        }
    }
}
