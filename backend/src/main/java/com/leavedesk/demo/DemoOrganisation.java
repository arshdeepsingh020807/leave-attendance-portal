package com.leavedesk.demo;

import static com.leavedesk.demo.DemoContext.run;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.security.AppUserDetailsService;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.department.DepartmentRepository;
import com.leavedesk.department.DepartmentRequest;
import com.leavedesk.department.DepartmentService;
import com.leavedesk.department.DepartmentService.DepartmentView;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.employee.api.CreateEmployeeRequest;
import com.leavedesk.employee.api.ProfileUpdateRequest;
import com.leavedesk.employee.service.EmployeeService;
import com.leavedesk.employee.service.ProfileService;
import com.leavedesk.holiday.Holiday;
import com.leavedesk.holiday.HolidayDtos.HolidayRequest;
import com.leavedesk.holiday.HolidayRepository;
import com.leavedesk.holiday.HolidayService;
import com.leavedesk.leave.type.LeaveTypeRepository;
import com.leavedesk.schedule.WorkSchedule;
import com.leavedesk.schedule.WorkScheduleRepository;
import com.leavedesk.settings.SettingsRequest;
import com.leavedesk.settings.SettingsService;
import com.leavedesk.settings.SettingsService.SettingsView;
import com.leavedesk.user.Role;
import com.leavedesk.user.UserAccount;
import com.leavedesk.user.UserAccountRepository;

/**
 * Settings, departments, people with their profiles, and holidays. Nobody can create the first account through
 * the API, so the demo administrator is stored directly (as BootstrapAdmin does); everyone else is created by that
 * administrator through {@link EmployeeService}.
 */
@Component
class DemoOrganisation {

    private static final Logger log = LoggerFactory.getLogger(DemoOrganisation.class);
    private static final List<String> LOCALITIES = List.of("Indiranagar", "Koramangala", "HSR Layout",
            "Whitefield", "Jayanagar", "Malleshwaram", "Marathahalli", "Electronic City", "Hebbal", "JP Nagar");
    private static final List<String> STREETS = List.of("1st Main Road", "2nd Cross", "3rd Main Road", "4th Cross",
            "5th Main Road", "8th Cross", "12th Main Road", "17th Cross");
    private static final List<String> RELATIVES = List.of("Sunita", "Ramesh", "Kavita", "Anil", "Geeta", "Mohan",
            "Lata", "Prakash");

    private final SettingsService settings;
    private final DepartmentService departmentService;
    private final DepartmentRepository departments;
    private final EmployeeService employeeService;
    private final ProfileService profiles;
    private final EmployeeRepository employees;
    private final UserAccountRepository users;
    private final WorkScheduleRepository schedules;
    private final HolidayService holidayService;
    private final HolidayRepository holidays;
    private final LeaveTypeRepository leaveTypes;
    private final AppUserDetailsService principals;
    private final AuditService audit;
    private final OrgTime time;
    private final JdbcClient jdbc;

    DemoOrganisation(SettingsService settings, DepartmentService departmentService, DepartmentRepository departments,
            EmployeeService employeeService, ProfileService profiles, EmployeeRepository employees,
            UserAccountRepository users, WorkScheduleRepository schedules, HolidayService holidayService,
            HolidayRepository holidays, LeaveTypeRepository leaveTypes, AppUserDetailsService principals,
            AuditService audit, OrgTime time, JdbcClient jdbc) {
        this.settings = settings;
        this.departmentService = departmentService;
        this.departments = departments;
        this.employeeService = employeeService;
        this.profiles = profiles;
        this.employees = employees;
        this.users = users;
        this.schedules = schedules;
        this.holidayService = holidayService;
        this.holidays = holidays;
        this.leaveTypes = leaveTypes;
        this.principals = principals;
        this.audit = audit;
        this.time = time;
        this.jdbc = jdbc;
    }

    /** Names the organisation and sets its time zone; returns the context every later step works in. */
    DemoContext configure() {
        SettingsView current = settings.get();
        settings.update(new SettingsRequest(DemoRoster.ORGANISATION, DemoRoster.ADDRESS, DemoRoster.TIME_ZONE,
                current.holidayReminderDays(), current.correctionWindowDays(), current.compOffValidityDays(),
                current.recalcOnHolidayChange(), current.version()));
        time.refresh();
        return new DemoContext(time.today(), time.now(), time.zone());
    }

    /** @param passwordHash the hash of the demo password, shared by every account */
    List<Employee> createPeople(DemoContext demo, String passwordHash) {
        Map<String, DepartmentView> created = new HashMap<>();
        DemoRoster.DEPARTMENTS.forEach(d -> created.put(d.code(),
                departmentService.create(new DepartmentRequest(d.code(), d.name(), d.description(), null, null))));
        WorkSchedule schedule = schedules.findByIsDefaultTrue().orElseThrow();
        Employee admin = createAdmin(demo, created, schedule, passwordHash);

        Map<String, Employee> byKey = new HashMap<>(Map.of(DemoRoster.ADMIN, admin));
        AuthenticatedUser actor = demo.person(DemoRoster.ADMIN);
        run(actor, () -> {
            for (DemoRoster.Person person : DemoRoster.PEOPLE.subList(1, DemoRoster.PEOPLE.size())) {
                Employee manager = person.manager() == null ? null : byKey.get(person.manager());
                long id = employeeService.create(new CreateEmployeeRequest(person.email(), person.code(),
                        person.firstName(), person.lastName(), person.designation(),
                        created.get(person.department()).id(), manager == null ? null : manager.getId(),
                        joiningDate(demo, person), person.type(), null, null, person.roles()), actor).employee().id();
                Employee employee = employees.findWithDetailsById(id).orElseThrow();
                employee.getUser().setPasswordHash(passwordHash);
                byKey.put(person.key(), employee);
            }
            admin.setManager(byKey.get(DemoRoster.find(DemoRoster.ADMIN).manager()));
            employees.saveAndFlush(admin);
            DemoRoster.DEPARTMENTS.forEach(d -> {
                DepartmentView view = created.get(d.code());
                Employee head = DemoRoster.PEOPLE.stream()
                        .filter(p -> p.department().equals(d.code()) && p.manager() == null)
                        .map(p -> byKey.get(p.key())).findFirst().orElseThrow();
                departmentService.update(view.id(), new DepartmentRequest(d.code(), d.name(), d.description(),
                        head.getId(), view.version()));
            });
        });
        employees.flush();

        List<Employee> staff = new ArrayList<>();
        for (DemoRoster.Person person : DemoRoster.PEOPLE) {
            Employee employee = byKey.get(person.key());
            AuthenticatedUser principal = principals.loadUserByUsername(person.email());
            demo.people.put(person.key(), principal);
            run(principal, () -> profiles.update(employee.getId(), profile(demo, person, employee.getVersion())));
            staff.add(employee);
        }
        return staff;
    }

    /** Holidays of every year the history touches and the next year; dates that already have one are kept. */
    void createHolidays(DemoContext demo) {
        int firstYear = demo.today.minusWeeks(DemoAttendance.WEEKS).getYear();
        int lastYear = demo.today.getYear() + 1;
        if (DemoRoster.HOLIDAYS.stream().noneMatch(h -> h.date().getYear() == demo.today.getYear())) {
            log.warn("The demo holiday list has no dates for {}; add them in Holidays.", demo.today.getYear());
        }
        run(demo.person(DemoRoster.HR), () -> DemoRoster.HOLIDAYS.stream()
                .filter(h -> h.date().getYear() >= firstYear && h.date().getYear() <= lastYear)
                .filter(h -> !holidays.existsByDate(h.date()))
                .forEach(h -> holidayService.create(new HolidayRequest(h.date(), h.name(), h.type(), null, null))));
        demo.calendar(schedules.findByIsDefaultTrue().orElseThrow(),
                holidays.findByDateBetweenOrderByDate(LocalDate.of(firstYear - 1, 1, 1),
                        LocalDate.of(lastYear, 12, 31)).stream().map(Holiday::getDate).collect(Collectors.toSet()),
                leaveTypes.findAll());
    }

    private Employee createAdmin(DemoContext demo, Map<String, DepartmentView> created, WorkSchedule schedule,
            String passwordHash) {
        DemoRoster.Person person = DemoRoster.PEOPLE.getFirst();
        UserAccount user = users.saveAndFlush(new UserAccount(person.email(), passwordHash,
                EnumSet.of(Role.EMPLOYEE, Role.ADMIN)));
        long policyId = jdbc.sql("SELECT id FROM leave_policy WHERE is_default").query(Long.class).single();
        Employee admin = employees.saveAndFlush(new Employee(user, person.code(), person.firstName(),
                person.lastName(), person.designation(),
                departments.findById(created.get(person.department()).id()).orElseThrow(),
                joiningDate(demo, person), policyId, schedule));
        audit.record(AuditCategory.USER, "DEMO_ADMIN_CREATED", "USER", user.getId(),
                "Created the demo administrator account " + person.email());
        demo.people.put(person.key(), principals.loadUserByUsername(person.email()));
        return admin;
    }

    /** A weekday some months before the seeding date. */
    private static LocalDate joiningDate(DemoContext demo, DemoRoster.Person person) {
        LocalDate date = demo.today.minusMonths(person.joinedMonthsAgo())
                .withDayOfMonth(1 + Math.floorMod(person.code().hashCode(), 20));
        while (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            date = date.plusDays(1);
        }
        return date;
    }

    private static ProfileUpdateRequest profile(DemoContext demo, DemoRoster.Person person, int version) {
        String phone = "+91 9" + (100_000_000 + demo.random.nextInt(900_000_000));
        String relativePhone = "+91 8" + (100_000_000 + demo.random.nextInt(900_000_000));
        LocalDate birth = demo.today.minusYears(23 + demo.random.nextInt(26)).minusDays(demo.random.nextInt(365));
        String address = (10 + demo.random.nextInt(890)) + ", " + STREETS.get(demo.random.nextInt(STREETS.size()))
                + ", " + LOCALITIES.get(demo.random.nextInt(LOCALITIES.size())) + ", Bengaluru";
        String relative = RELATIVES.get(demo.random.nextInt(RELATIVES.size())) + " " + person.lastName();
        return new ProfileUpdateRequest(phone, birth, address, relative, relativePhone, version);
    }
}
