package com.leavedesk.report;

import static com.leavedesk.report.ReportResult.column;
import static com.leavedesk.report.ReportResult.number;
import static com.leavedesk.report.ReportResult.text;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToLongFunction;
import java.util.stream.IntStream;

import org.springframework.stereotype.Component;

import com.leavedesk.attendance.record.domain.AttendanceDay;
import com.leavedesk.attendance.record.domain.AttendanceSummary;
import com.leavedesk.attendance.record.service.AttendanceHistoryService;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceHistory;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.department.Department;
import com.leavedesk.employee.Employee;
import com.leavedesk.report.ReportResult.Column;
import com.leavedesk.report.ReportResult.ColumnType;
import com.leavedesk.report.ReportResult.Content;
import com.leavedesk.report.ReportResult.Metric;
import com.leavedesk.schedule.WorkSchedule;

/**
 * Reports derived from attendance history (REQ-RPT-01, 02, 03, 06, 07, 08). Every figure comes from
 * {@link AttendanceHistoryService}, the same derivation the attendance pages use.
 */
@Component
public class AttendanceReports {

    private static final Column CODE = text("employeeCode", "Employee code");
    private static final Column NAME = text("employee", "Employee");
    private static final Column DEPARTMENT = text("department", "Department");

    private final AttendanceHistoryService history;
    private final ReportEmployees employees;
    private final OrgTime time;

    public AttendanceReports(AttendanceHistoryService history, ReportEmployees employees, OrgTime time) {
        this.history = history;
        this.employees = employees;
        this.time = time;
    }

    private record Person(Employee employee, List<AttendanceDay> days, AttendanceFigures figures) {

        List<Object> cells(Object... values) {
            List<Object> row = new ArrayList<>(Arrays.asList(employee.getEmployeeCode(), employee.getFullName(),
                    employee.getDepartment().getName()));
            row.addAll(Arrays.asList(values));
            return row;
        }
    }

    public Content build(ReportQuery query) {
        return switch (query.type()) {
            case MONTHLY_ATTENDANCE -> monthly(people(query));
            case EMPLOYEE_ATTENDANCE -> individual(query);
            case DEPARTMENT_SUMMARY -> departments(people(query));
            case ABSENTEEISM -> absenteeism(people(query));
            case LATE_ARRIVALS -> lateArrivals(people(query));
            case WORKING_HOURS -> workingHours(people(query));
            default -> throw new IllegalArgumentException("Not an attendance report: " + query.type());
        };
    }

    private List<Person> people(ReportQuery query) {
        return people(employees.load(query), query);
    }

    private List<Person> people(List<Employee> staff, ReportQuery query) {
        List<AttendanceHistory> histories = history.range(staff, query.from(), query.to());
        return IntStream.range(0, staff.size()).mapToObj(i -> new Person(staff.get(i), histories.get(i).days(),
                AttendanceFigures.of(histories.get(i).days()))).toList();
    }

    private Content monthly(List<Person> people) {
        List<Column> columns = List.of(CODE, NAME, DEPARTMENT, number("workingDays", "Working days"),
                number("present", "Present"), number("halfDays", "Half days"), number("shortDays", "Short days"),
                number("absent", "Absent"), number("leaveDays", "Leave days"), number("late", "Late arrivals"),
                number("earlyDepartures", "Early departures"), number("missingCheckouts", "Missing check-outs"),
                number("workedHours", "Worked hours"));
        List<List<Object>> rows = people.stream().map(person -> {
            AttendanceSummary s = person.figures().summary();
            return person.cells(s.workingDays(), s.present(), s.halfDays(), s.shortDays(), s.absent(),
                    person.figures().leaveDays(), s.late(), s.earlyDepartures(), s.missingCheckouts(),
                    person.figures().workedHours());
        }).toList();
        return new Content(columns, rows, List.of(
                new Metric("Employees", people.size()),
                new Metric("Working days", sum(people, s -> s.workingDays())),
                new Metric("Present days", sum(people, s -> s.present())),
                new Metric("Absent days", sum(people, s -> s.absent())),
                new Metric("Leave days", leaveDays(people)),
                new Metric("Late arrivals", sum(people, s -> s.late())),
                new Metric("Worked hours", ReportMath.hours(minutes(people)))));
    }

    private Content individual(ReportQuery query) {
        Person person = people(List.of(employees.one(query.employeeId())), query).getFirst();
        List<Column> columns = List.of(column("date", "Date", ColumnType.DATE), text("day", "Day"),
                text("status", "Status"), column("checkIn", "Check-in", ColumnType.TIME),
                column("checkOut", "Check-out", ColumnType.TIME), number("workedHours", "Worked hours"),
                text("late", "Late"), text("earlyDeparture", "Early departure"), text("leave", "Leave"),
                text("holiday", "Holiday"));
        List<List<Object>> rows = person.days().stream().map(day -> {
            boolean recorded = day.checkIn() != null;
            return Arrays.<Object>asList(day.date(), day.date().getDayOfWeek().getDisplayName(TextStyle.SHORT,
                            Locale.ENGLISH), Labels.day(day.status()),
                    recorded ? day.checkIn().toLocalTime() : null,
                    day.checkOut() == null ? null : day.checkOut().toLocalTime(),
                    day.workedMinutes() == null ? null : ReportMath.hours(day.workedMinutes()),
                    recorded ? yesNo(day.late()) : null, day.checkOut() == null ? null : yesNo(day.earlyDeparture()),
                    Labels.leave(day.leave()), day.holiday());
        }).toList();
        AttendanceFigures f = person.figures();
        AttendanceSummary s = f.summary();
        return new Content(columns, rows, List.of(
                new Metric("Working days", s.workingDays()), new Metric("Present", s.present()),
                new Metric("Half days", s.halfDays()), new Metric("Short days", s.shortDays()),
                new Metric("Absent", s.absent()), new Metric("Leave days", f.leaveDays()),
                new Metric("Late arrivals", s.late()), new Metric("Early departures", s.earlyDepartures()),
                new Metric("Missing check-outs", s.missingCheckouts()), new Metric("Worked hours", f.workedHours()),
                new Metric("Average hours per day", f.averageHours())));
    }

    private Content departments(List<Person> people) {
        Map<Department, List<Person>> byDepartment = new LinkedHashMap<>();
        people.stream().sorted(Comparator.comparing(person -> person.employee().getDepartment().getName(),
                        String.CASE_INSENSITIVE_ORDER))
                .forEach(person -> byDepartment.computeIfAbsent(person.employee().getDepartment(),
                        department -> new ArrayList<>()).add(person));
        List<Column> columns = List.of(text("department", "Department"), number("headcount", "Headcount"),
                number("workingDays", "Working days"), number("attended", "Days attended"),
                number("absent", "Days absent"), number("attendanceRate", "Attendance rate (%)"),
                number("leaveDays", "Leave days"), number("late", "Late arrivals"));
        List<List<Object>> rows = byDepartment.entrySet().stream().map(entry -> {
            List<Person> members = entry.getValue();
            long attended = attended(members);
            long absent = sum(members, s -> s.absent());
            return Arrays.<Object>asList(entry.getKey().getName(), members.size(),
                    sum(members, s -> s.workingDays()), attended, absent, ReportMath.percent(attended,
                            attended + absent), leaveDays(members), sum(members, s -> s.late()));
        }).toList();
        long attended = attended(people);
        long absent = sum(people, s -> s.absent());
        return new Content(columns, rows, List.of(
                new Metric("Departments", byDepartment.size()), new Metric("Employees", people.size()),
                new Metric("Attendance rate (%)", rateOrDash(ReportMath.percent(attended, attended + absent))),
                new Metric("Leave days", leaveDays(people)), new Metric("Late arrivals", sum(people, s -> s.late()))));
    }

    private Content absenteeism(List<Person> people) {
        List<Person> absent = people.stream().filter(person -> person.figures().summary().absent() > 0)
                .sorted(Comparator.comparingInt((Person person) -> person.figures().summary().absent()).reversed()
                        .thenComparing(person -> person.figures().absenceRate(), Comparator.reverseOrder()))
                .toList();
        List<Column> columns = List.of(number("rank", "Rank"), CODE, NAME, DEPARTMENT,
                number("workingDays", "Working days"), number("attended", "Days attended"),
                number("absent", "Days absent"), number("leaveDays", "Leave days"),
                number("absenceRate", "Absence rate (%)"));
        List<List<Object>> rows = new ArrayList<>();
        int rank = 0;
        for (int i = 0; i < absent.size(); i++) {
            AttendanceFigures f = absent.get(i).figures();
            if (i == 0 || !sameStanding(absent.get(i - 1).figures(), f)) {
                rank = i + 1;
            }
            rows.add(absent.get(i).cells(f.summary().workingDays(), f.attended(), f.summary().absent(),
                    f.leaveDays(), f.absenceRate()));
            rows.getLast().addFirst(rank);
        }
        long attended = attended(people);
        long absentDays = sum(people, s -> s.absent());
        return new Content(columns, rows, List.of(
                new Metric("Employees", people.size()), new Metric("Employees with absences", absent.size()),
                new Metric("Days absent", absentDays),
                new Metric("Absence rate (%)", rateOrDash(ReportMath.percent(absentDays, attended + absentDays)))));
    }

    /** Equal absent days and absence rate share a rank (1, 1, 3). */
    private static boolean sameStanding(AttendanceFigures a, AttendanceFigures b) {
        return a.summary().absent() == b.summary().absent() && a.absenceRate().compareTo(b.absenceRate()) == 0;
    }

    private Content lateArrivals(List<Person> people) {
        ZoneId zone = time.zone();
        record Late(int order, Person person, AttendanceDay day) {
        }
        List<Late> late = new ArrayList<>();
        for (int i = 0; i < people.size(); i++) {
            for (AttendanceDay day : people.get(i).days()) {
                if (day.late() && day.checkIn() != null) {
                    late.add(new Late(i, people.get(i), day));
                }
            }
        }
        late.sort(Comparator.comparing((Late entry) -> entry.day().date()).thenComparingInt(Late::order));
        Content.requireRowLimit(late.size());
        List<Column> columns = List.of(column("date", "Date", ColumnType.DATE), CODE, NAME, DEPARTMENT,
                column("scheduledStart", "Scheduled start", ColumnType.TIME),
                column("checkIn", "Check-in", ColumnType.TIME), number("minutesLate", "Minutes after start"));
        long total = 0;
        long longest = 0;
        List<List<Object>> rows = new ArrayList<>();
        for (Late entry : late) {
            WorkSchedule schedule = entry.person().employee().getWorkSchedule();
            long minutes = AttendanceFigures.minutesAfterStart(entry.day(), schedule, zone);
            total += minutes;
            longest = Math.max(longest, minutes);
            List<Object> row = entry.person().cells(AttendanceFigures.scheduledStart(entry.day(), schedule, zone),
                    entry.day().checkIn().toLocalTime(), minutes);
            row.addFirst(entry.day().date());
            rows.add(row);
        }
        return new Content(columns, rows, List.of(
                new Metric("Late arrivals", late.size()),
                new Metric("Employees late", (int) late.stream().map(Late::order).distinct().count()),
                new Metric("Average minutes after start", rateOrDash(ReportMath.average(total, late.size()))),
                new Metric("Longest delay (minutes)", longest)));
    }

    private Content workingHours(List<Person> people) {
        List<Column> columns = List.of(CODE, NAME, DEPARTMENT, number("daysWorked", "Days worked"),
                number("totalHours", "Total hours"), number("averageHours", "Average hours per day"),
                number("belowFullDay", "Days below full day"));
        List<List<Object>> rows = people.stream().map(person -> person.cells(person.figures().closedDays(),
                person.figures().workedHours(), person.figures().averageHours(), person.figures().belowFullDay()))
                .toList();
        int days = people.stream().mapToInt(person -> person.figures().closedDays()).sum();
        long minutes = minutes(people);
        return new Content(columns, rows, List.of(
                new Metric("Employees", people.size()), new Metric("Days worked", days),
                new Metric("Total hours", ReportMath.hours(minutes)),
                new Metric("Average hours per day", ReportMath.averageHours(minutes, days)),
                new Metric("Days below full day",
                        people.stream().mapToInt(person -> person.figures().belowFullDay()).sum())));
    }

    private static long sum(List<Person> people, ToLongFunction<AttendanceSummary> field) {
        return people.stream().mapToLong(person -> field.applyAsLong(person.figures().summary())).sum();
    }

    private static long attended(List<Person> people) {
        return people.stream().mapToLong(person -> person.figures().attended()).sum();
    }

    private static long minutes(List<Person> people) {
        return sum(people, AttendanceSummary::workedMinutes);
    }

    private static BigDecimal leaveDays(List<Person> people) {
        return ReportMath.days(people.stream().map(person -> person.figures().summary().leaveDays())
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static Object rateOrDash(BigDecimal value) {
        return value == null ? "–" : value;
    }

    private static String yesNo(boolean value) {
        return value ? "Yes" : "No";
    }
}
