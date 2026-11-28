package com.leavedesk.attendance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.department.Department;
import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import jakarta.persistence.EntityManagerFactory;

/** Fixtures for attendance integration tests. The organisation zone is Asia/Kolkata unless a test changes it. */
public abstract class AttendanceIntegrationTest extends IntegrationTest {

    protected static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Autowired
    protected OrgTime orgTime;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @AfterEach
    void forgetCachedZone() {
        orgTime.refresh();
    }

    /**
     * A new employee whose principal is re-read after the creating transaction commits. TestData's own principal is
     * loaded before the user_role rows are flushed, so it carries no roles or permissions.
     */
    protected Person person(Department department, Person manager, Role... roles) {
        return signedIn(data.employee(department, manager, roles));
    }

    protected Person joiner(Department department, LocalDate joiningDate) {
        return signedIn(data.person(department, null, joiningDate));
    }

    private Person signedIn(Person person) {
        return new Person(person.user(), person.employee(), data.principal(person));
    }

    protected static Instant ist(LocalDate date, String time) {
        return LocalDateTime.of(date, LocalTime.parse(time)).atZone(IST).toInstant();
    }

    /** Pins the server clock to a wall-clock time in India. */
    protected void at(LocalDate date, String time) {
        clock.set(ist(date, time));
    }

    /** Stores a record directly, as if it had been written earlier. A null check-out leaves the day open. */
    protected long record(Person person, LocalDate date, String in, String out, String status, boolean late) {
        Integer worked = out == null ? null : (int) Duration.between(ist(date, in), ist(date, out)).toMinutes();
        return jdbc.sql("""
                        INSERT INTO attendance_record (employee_id, work_date, check_in_at, check_out_at,
                                                       worked_minutes, status, late, early_departure)
                        VALUES (?, ?, ?, ?, ?, ?, ?, FALSE) RETURNING id""")
                .params(person.employeeId(), date, utc(ist(date, in)), out == null ? null : utc(ist(date, out)),
                        worked, status, late)
                .query(Long.class).single();
    }

    protected void approvedLeave(Person person, LocalDate from, LocalDate to, String session) {
        leave(person, from, to, session, "APPROVED");
    }

    protected void leave(Person person, LocalDate from, LocalDate to, String session, String status) {
        jdbc.sql("""
                        INSERT INTO leave_request (employee_id, leave_type_id, start_date, end_date, original_end_date,
                                                   session, days, reason, status)
                        VALUES (?, (SELECT id FROM leave_type WHERE code = 'CL'), ?, ?, ?, ?, 1, 'Family event', ?)""")
                .params(person.employeeId(), from, to, to, session, status).update();
    }

    protected void holiday(LocalDate date, String name) {
        jdbc.sql("INSERT INTO holiday (holiday_date, name, type) VALUES (?, ?, 'PUBLIC')").params(date, name).update();
    }

    protected int count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Integer.class).single();
    }

    protected int records() {
        return count("SELECT count(*) FROM attendance_record");
    }

    /** The person's principal with exactly the given permissions, for wrong-role checks. */
    protected static AuthenticatedUser withOnly(Person person, Permission... permissions) {
        return new AuthenticatedUser(person.userId(), person.employeeId(), person.email(), "Limited user",
                Set.of(Role.ADMIN), permissions.length == 0 ? Set.of() : EnumSet.copyOf(List.of(permissions)), true,
                null);
    }

    /** Counts the JDBC statements Hibernate prepares while the action runs. */
    protected long statements(ThrowingRunnable action) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            action.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    /** Starts every task at the same moment and returns their results in submission order. */
    protected static <T> List<T> inParallel(int threads, Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @FunctionalInterface
    protected interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
