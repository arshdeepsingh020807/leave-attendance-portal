package com.leavedesk.support;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import com.leavedesk.common.security.AppUserDetailsService;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.department.Department;
import com.leavedesk.department.DepartmentRepository;
import com.leavedesk.employee.Employee;
import com.leavedesk.employee.EmployeeRepository;
import com.leavedesk.schedule.WorkScheduleRepository;
import com.leavedesk.user.Role;
import com.leavedesk.user.UserAccount;
import com.leavedesk.user.UserAccountRepository;

/** Builds people and departments directly through repositories, independent of the feature services under test. */
@TestComponent
public class TestData {

    public static final String PASSWORD = "Correct-Horse-42";

    private final AtomicInteger sequence = new AtomicInteger();
    private final UserAccountRepository users;
    private final EmployeeRepository employees;
    private final DepartmentRepository departments;
    private final WorkScheduleRepository schedules;
    private final PasswordEncoder passwordEncoder;
    private final AppUserDetailsService userDetails;
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;

    public TestData(UserAccountRepository users, EmployeeRepository employees, DepartmentRepository departments,
            WorkScheduleRepository schedules, PasswordEncoder passwordEncoder, AppUserDetailsService userDetails,
            JdbcClient jdbc, TransactionTemplate transactions) {
        this.users = users;
        this.employees = employees;
        this.departments = departments;
        this.schedules = schedules;
        this.passwordEncoder = passwordEncoder;
        this.userDetails = userDetails;
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    public record Person(UserAccount user, Employee employee, AuthenticatedUser principal) {

        public long userId() {
            return user.getId();
        }

        public long employeeId() {
            return employee.getId();
        }

        public String email() {
            return user.getEmail();
        }
    }

    public Department department(String code, String name) {
        return departments.save(new Department(code, name, null));
    }

    public Person employee(Department department, Person manager, Role... extraRoles) {
        return person(department, manager, LocalDate.of(2024, 1, 1), extraRoles);
    }

    public Person person(Department department, Person manager, LocalDate joiningDate, Role... extraRoles) {
        int n = sequence.incrementAndGet();
        Set<Role> roles = EnumSet.of(Role.EMPLOYEE, extraRoles);
        Person created = transactions.execute(status -> {
            UserAccount user = users.save(new UserAccount("person" + n + "@example.com",
                    passwordEncoder.encode(PASSWORD), roles));
            long policyId = jdbc.sql("SELECT id FROM leave_policy WHERE is_default").query(Long.class).single();
            Employee employee = new Employee(user, "EMP-" + (1000 + n), "Person", "Number" + n, "Engineer",
                    department, joiningDate, policyId, schedules.findByIsDefaultTrue().orElseThrow());
            employee.setManager(manager == null ? null : manager.employee());
            employees.save(employee);
            return new Person(user, employee, null);
        });
        // Load the principal after commit, when the role rows are visible to the JDBC-based user details service.
        return new Person(created.user(), created.employee(), userDetails.loadUserByUsername(created.email()));
    }

    /** Re-reads a person's principal, for example after their roles changed. */
    public AuthenticatedUser principal(Person person) {
        return userDetails.loadUserByUsername(person.email());
    }

    public void deactivate(Person person) {
        jdbc.sql("UPDATE app_user SET active = FALSE WHERE id = ?").param(person.userId()).update();
    }
}
