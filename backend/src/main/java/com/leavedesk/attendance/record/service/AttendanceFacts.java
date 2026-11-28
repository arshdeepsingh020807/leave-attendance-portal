package com.leavedesk.attendance.record.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.attendance.record.domain.ApprovedLeave;
import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceRecord;
import com.leavedesk.attendance.record.domain.RecordState;
import com.leavedesk.attendance.record.domain.WorkDay;
import com.leavedesk.attendance.record.repo.ApprovedLeaveReader;
import com.leavedesk.attendance.record.repo.AttendanceRecordRepository;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.employee.Employee;
import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.WorkingCalendar;

/** Loads the holidays, approved leave and attendance records that attendance decisions and views are built from. */
@Service
public class AttendanceFacts {

    private final WorkingCalendar calendar;
    private final ApprovedLeaveReader leave;
    private final AttendanceRecordRepository records;
    private final OrgTime time;

    public AttendanceFacts(WorkingCalendar calendar, ApprovedLeaveReader leave, AttendanceRecordRepository records,
            OrgTime time) {
        this.calendar = calendar;
        this.leave = leave;
        this.records = records;
        this.time = time;
    }

    /** Facts for a date range and any number of employees, in three queries. */
    public record Range(Map<LocalDate, Holiday> holidays, Map<Long, Map<LocalDate, ApprovedLeave>> leave,
            Map<Long, Map<LocalDate, RecordState>> records) {

        public AttendanceDay day(Employee employee, LocalDate date, LocalDate today, ZoneId zone) {
            Holiday holiday = holidays.get(date);
            boolean employed = !date.isBefore(employee.getJoiningDate())
                    && (employee.getExitDate() == null || !date.isAfter(employee.getExitDate()));
            return AttendanceDay.derive(date, today, employed,
                    WorkingCalendar.kindOf(employee.getWorkSchedule(), date, holidays),
                    holiday == null ? null : holiday.getName(), find(leave, employee.getId(), date),
                    find(records, employee.getId(), date), zone);
        }

        private static <T> T find(Map<Long, Map<LocalDate, T>> byEmployee, long employeeId, LocalDate date) {
            return byEmployee.getOrDefault(employeeId, Map.of()).get(date);
        }
    }

    @Transactional(readOnly = true)
    public Range load(Collection<Long> employeeIds, LocalDate from, LocalDate to) {
        Map<Long, Map<LocalDate, RecordState>> byEmployee = new HashMap<>();
        List<AttendanceRecord> found = employeeIds.isEmpty() ? List.of()
                : records.findForEmployees(employeeIds, from, to);
        for (AttendanceRecord record : found) {
            byEmployee.computeIfAbsent(record.getEmployee().getId(), id -> new HashMap<>())
                    .put(record.getWorkDate(), record.state());
        }
        return new Range(calendar.holidaysBetween(from, to), leave.between(employeeIds, from, to), byEmployee);
    }

    /** The rule inputs for one employee and date, in two queries. */
    @Transactional(readOnly = true)
    public WorkDay workDay(Employee employee, LocalDate date) {
        ApprovedLeave approved = leave.between(List.of(employee.getId()), date, date)
                .getOrDefault(employee.getId(), Map.of()).get(date);
        return new WorkDay(date, calendar.kindOf(employee.getWorkSchedule(), date),
                approved == null ? null : approved.session(), employee.getWorkSchedule(), time.zone());
    }
}
