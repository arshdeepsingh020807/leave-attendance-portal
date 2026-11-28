package com.leavedesk.attendance.record.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceRecord;
import com.leavedesk.attendance.record.domain.AttendanceRules;
import com.leavedesk.attendance.record.domain.AttendanceSource;
import com.leavedesk.attendance.record.domain.LeaveSession;
import com.leavedesk.attendance.record.domain.WorkDay;
import com.leavedesk.attendance.record.repo.AttendanceEmployeeRepository;
import com.leavedesk.attendance.record.repo.AttendanceRecordInserter;
import com.leavedesk.attendance.record.repo.AttendanceRecordRepository;
import com.leavedesk.attendance.record.service.AttendanceViews.HolidayName;
import com.leavedesk.attendance.record.service.AttendanceViews.RecordView;
import com.leavedesk.attendance.record.service.AttendanceViews.ScheduleView;
import com.leavedesk.attendance.record.service.AttendanceViews.TodayRecord;
import com.leavedesk.attendance.record.service.AttendanceViews.TodayStatus;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.employee.Employee;
import com.leavedesk.schedule.WorkSchedule;

/**
 * Self-service check-in and check-out. Both use the server clock only; the work date is the current date in the
 * organisation's time zone. Overnight shifts are not supported: a check-out always closes today's record.
 */
@Service
public class AttendanceService {

    private final AttendanceEmployeeRepository employees;
    private final AttendanceRecordRepository records;
    private final AttendanceRecordInserter inserter;
    private final AttendanceFacts facts;
    private final OrgTime time;

    public AttendanceService(AttendanceEmployeeRepository employees, AttendanceRecordRepository records,
            AttendanceRecordInserter inserter, AttendanceFacts facts, OrgTime time) {
        this.employees = employees;
        this.records = records;
        this.inserter = inserter;
        this.facts = facts;
        this.time = time;
    }

    @Transactional
    public RecordView checkIn(long employeeId) {
        Employee employee = employee(employeeId);
        Instant now = time.now();
        LocalDate today = time.dateOf(now);
        if (!employee.isActive()) {
            throw ApiException.rule("Attendance cannot be recorded for an inactive employee.");
        }
        if (today.isBefore(employee.getJoiningDate())) {
            throw ApiException.rule("You can check in from your joining date, " + employee.getJoiningDate() + ".");
        }
        WorkDay day = facts.workDay(employee, today);
        if (day.leave() == LeaveSession.FULL_DAY) {
            throw ApiException.rule("You are on approved leave today. Cancel the leave before checking in.");
        }
        if (!inserter.insertIfAbsent(employeeId, today, now, AttendanceRules.isLate(day, now), AttendanceSource.SELF,
                now)) {
            throw new ApiException(ErrorCode.ALREADY_CHECKED_IN);
        }
        return RecordView.of(records.findForUpdate(employeeId, today).orElseThrow().state(), today, time.zone());
    }

    /** Locks today's record so concurrent check-outs (or an HR edit) are applied one at a time. */
    @Transactional
    public RecordView checkOut(long employeeId) {
        Instant now = time.now();
        LocalDate today = time.dateOf(now);
        AttendanceRecord record = records.findForUpdate(employeeId, today)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_CHECKED_IN));
        if (record.getCheckOut() != null) {
            throw new ApiException(ErrorCode.ALREADY_CHECKED_OUT);
        }
        if (!now.isAfter(record.getCheckIn())) {
            throw ApiException.rule("Check-out must be later than check-in.");
        }
        WorkDay day = facts.workDay(employee(employeeId), today);
        record.apply(record.getCheckIn(), now, AttendanceRules.assess(day, record.getCheckIn(), now),
                AttendanceSource.SELF, now);
        records.flush();
        return RecordView.of(record.state(), today, time.zone());
    }

    @Transactional(readOnly = true)
    public TodayStatus today(long employeeId) {
        Employee employee = employee(employeeId);
        Instant now = time.now();
        LocalDate today = time.dateOf(now);
        ZoneId zone = time.zone();
        AttendanceDay day = facts.load(List.of(employeeId), today, today).day(employee, today, today, zone);
        boolean checkedIn = day.checkIn() != null;
        boolean canCheckIn = !checkedIn && employee.isActive() && !today.isBefore(employee.getJoiningDate())
                && (day.leave() == null || !day.leave().isFullDay());
        WorkSchedule schedule = employee.getWorkSchedule();
        return new TodayStatus(today, day.kind(), day.holiday() == null ? null : new HolidayName(day.holiday()),
                day.leave(),
                checkedIn ? new TodayRecord(day.checkIn(), day.checkOut(), day.workedMinutes(), day.status(),
                        day.late(), day.earlyDeparture()) : null,
                new ScheduleView(schedule.getStartTime(), schedule.getEndTime(), schedule.getGraceMinutes()),
                canCheckIn, checkedIn && day.checkOut() == null, AttendanceViews.offset(now, zone));
    }

    private Employee employee(long employeeId) {
        return employees.findWithSchedule(employeeId).orElseThrow(() -> ApiException.notFound("Employee"));
    }
}
