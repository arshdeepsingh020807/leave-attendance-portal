package com.leavedesk.demo;

import static com.leavedesk.demo.DemoContext.as;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.leavedesk.attendance.correction.service.CorrectionService;
import com.leavedesk.attendance.record.domain.ApprovedLeave;
import com.leavedesk.attendance.record.domain.AttendanceRules;
import com.leavedesk.attendance.record.domain.AttendanceRules.Assessment;
import com.leavedesk.attendance.record.domain.LeaveSession;
import com.leavedesk.attendance.record.domain.WorkDay;
import com.leavedesk.attendance.record.service.AttendanceFacts;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.employee.Employee;
import com.leavedesk.holiday.WorkingCalendar;
import com.leavedesk.holiday.WorkingCalendar.DayKind;
import com.leavedesk.leave.compoff.CompOffDtos;
import com.leavedesk.leave.compoff.CompOffDtos.CompOffResponse;
import com.leavedesk.leave.compoff.CompOffService;

/**
 * About three months of attendance up to yesterday. Records are written in one batch, as if each person had
 * checked in and out themselves, with every outcome (worked minutes, status, late, early departure) computed by
 * {@link AttendanceRules} from the same facts the check-out uses, including approved leave. The weekend work then
 * earns comp-off and one missing check-out gets a correction request, both through their services.
 */
@Component
class DemoAttendance {

    static final int WEEKS = 13;
    private static final String WEEKEND_WORKER = "aditya.kumar";
    private static final String INSERT = """
            INSERT INTO attendance_record (employee_id, work_date, check_in_at, check_out_at, worked_minutes, status,
                                           late, early_departure, source, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'SELF', ?, ?)""";

    private final AttendanceFacts facts;
    private final CompOffService compOff;
    private final CorrectionService corrections;
    private final JdbcTemplate jdbc;

    DemoAttendance(AttendanceFacts facts, CompOffService compOff, CorrectionService corrections, JdbcTemplate jdbc) {
        this.facts = facts;
        this.compOff = compOff;
        this.corrections = corrections;
        this.jdbc = jdbc;
    }

    void seed(DemoContext demo, List<Employee> staff) {
        LocalDate from = demo.today.minusWeeks(WEEKS);
        LocalDate to = demo.today.minusDays(1);
        AttendanceFacts.Range range = facts.load(staff.stream().map(Employee::getId).toList(), from, to);
        Map<String, LocalDate> missingCheckOut = Map.of(DemoRoster.EMPLOYEE, demo.back(4), "rahul.nair",
                demo.back(9));
        LocalDate saturday = demo.recentSaturday();
        LocalTime forgottenCheckIn = null;
        List<Object[]> rows = new ArrayList<>();
        for (Employee employee : staff) {
            String key = DemoSeeder.keyOf(employee);
            LocalDate first = employee.getJoiningDate().isAfter(from) ? employee.getJoiningDate() : from;
            for (LocalDate date = first; !date.isAfter(to); date = date.plusDays(1)) {
                DayKind kind = WorkingCalendar.kindOf(employee.getWorkSchedule(), date, range.holidays());
                ApprovedLeave leave = range.leave().getOrDefault(employee.getId(), Map.of()).get(date);
                boolean weekendWork = key.equals(WEEKEND_WORKER) && date.equals(saturday);
                if ((kind != DayKind.WORKING && !weekendWork) || (leave != null && leave.isFullDay())) {
                    continue;
                }
                WorkDay day = new WorkDay(date, kind, leave == null ? null : leave.session(),
                        employee.getWorkSchedule(), demo.zone);
                boolean forgot = date.equals(missingCheckOut.get(key));
                LocalTime[] times = weekendWork
                        ? new LocalTime[] {demo.around(LocalTime.of(9, 50), 5), demo.around(LocalTime.of(18, 20), 5)}
                        : times(demo, day, forgot);
                if (times == null) {
                    continue;
                }
                if (forgot && key.equals(DemoRoster.EMPLOYEE)) {
                    forgottenCheckIn = times[0].truncatedTo(ChronoUnit.MINUTES);
                }
                rows.add(row(employee, day, demo.at(date, times[0]), forgot ? null : demo.at(date, times[1])));
            }
        }
        jdbc.batchUpdate(INSERT, rows);

        AuthenticatedUser worker = demo.person(WEEKEND_WORKER);
        CompOffResponse claim = as(worker, () -> compOff.submit(worker, new CompOffDtos.SubmitRequest(saturday,
                "Production database migration over the weekend")));
        AuthenticatedUser reviewer = demo.person(DemoRoster.HR2);
        as(reviewer, () -> compOff.approve(reviewer, claim.id(), claim.version(),
                "Thanks for supporting the release."));

        AuthenticatedUser employee = demo.person(DemoRoster.EMPLOYEE);
        LocalTime checkIn = forgottenCheckIn;
        as(employee, () -> corrections.submit(employee, missingCheckOut.get(DemoRoster.EMPLOYEE), checkIn,
                LocalTime.of(18, 41), "Forgot to check out after the sprint review."));
    }

    /**
     * Check-in and check-out times for one day, or null for an absence. Most days run from 09:10–09:45 to
     * 18:30–19:15; a few are late, end early, are half or short days, or are missed. Half-day leave moves arrival
     * or departure to the middle of the day.
     */
    private static LocalTime[] times(DemoContext demo, WorkDay day, boolean forced) {
        int roll = forced ? 999 : demo.random.nextInt(1000);
        LeaveSession leave = day.leave();
        if (leave == LeaveSession.FIRST_HALF) {
            return pair(demo.around(LocalTime.of(13, 45), 25), demo.around(LocalTime.of(18, 30), 40));
        }
        if (leave == LeaveSession.SECOND_HALF) {
            return pair(demo.around(LocalTime.of(9, 10), 30), demo.around(LocalTime.of(14, 0), 20));
        }
        if (roll < 15) {
            return null;
        }
        if (roll < 75) {
            return pair(demo.around(LocalTime.of(9, 46), 45), demo.around(LocalTime.of(18, 35), 40));
        }
        if (roll < 115) {
            return pair(demo.around(LocalTime.of(9, 10), 30), demo.around(LocalTime.of(17, 0), 75));
        }
        if (roll < 135) {
            LocalTime in = demo.around(LocalTime.of(9, 15), 30);
            return pair(in, in.plusMinutes(roll < 130 ? 250 + demo.random.nextInt(50) : 150 + demo.random.nextInt(60)));
        }
        return pair(demo.around(LocalTime.of(9, 10), 35), demo.around(LocalTime.of(18, 30), 45));
    }

    private static LocalTime[] pair(LocalTime in, LocalTime out) {
        return new LocalTime[] {in, out};
    }

    private static Object[] row(Employee employee, WorkDay day, Instant in, Instant out) {
        Instant updated = out == null ? in : out;
        if (out == null) {
            return new Object[] {employee.getId(), day.date(), utc(in), null, null, null,
                    AttendanceRules.isLate(day, in), false, utc(in), utc(updated)};
        }
        Assessment outcome = AttendanceRules.assess(day, in, out);
        return new Object[] {employee.getId(), day.date(), utc(in), utc(out), outcome.workedMinutes(),
                outcome.status().name(), outcome.late(), outcome.earlyDeparture(), utc(in), utc(updated)};
    }

    private static Object utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
