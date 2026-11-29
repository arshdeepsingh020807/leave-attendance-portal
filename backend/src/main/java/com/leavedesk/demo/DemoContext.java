package com.leavedesk.demo;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.leave.type.LeaveType;
import com.leavedesk.schedule.WorkSchedule;

/**
 * State shared by the seeding steps: the people created so far, the leave types, the deterministic random source
 * and working-day arithmetic relative to the seeding date.
 */
final class DemoContext {

    /** A fixed seed makes the generated attendance reproducible for a given seeding date. */
    static final long RANDOM_SEED = 20_261_128L;

    final LocalDate today;
    final Instant now;
    final ZoneId zone;
    final Random random = new Random(RANDOM_SEED);
    final Map<String, AuthenticatedUser> people = new LinkedHashMap<>();
    private final Map<String, LeaveType> types = new LinkedHashMap<>();
    private WorkSchedule schedule;
    private Set<LocalDate> holidays = Set.of();

    DemoContext(LocalDate today, Instant now, ZoneId zone) {
        this.today = today;
        this.now = now;
        this.zone = zone;
    }

    void calendar(WorkSchedule workSchedule, Set<LocalDate> holidayDates, List<LeaveType> leaveTypes) {
        schedule = workSchedule;
        holidays = holidayDates;
        leaveTypes.forEach(type -> types.put(type.getCode(), type));
    }

    AuthenticatedUser person(String key) {
        AuthenticatedUser user = people.get(key);
        if (user == null) {
            throw new IllegalArgumentException("Unknown demo person " + key);
        }
        return user;
    }

    LeaveType type(String code) {
        return types.get(code);
    }

    List<LeaveType> leaveTypes() {
        return List.copyOf(types.values());
    }

    /** Runs the action with {@code actor} as the signed-in user, so audit entries name the right person. */
    static <T> T as(AuthenticatedUser actor, Supplier<T> action) {
        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor, null,
                actor.getAuthorities()));
        SecurityContextHolder.setContext(context);
        try {
            return action.get();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    static void run(AuthenticatedUser actor, Runnable action) {
        as(actor, () -> {
            action.run();
            return null;
        });
    }

    boolean isWorkingDay(LocalDate date) {
        return schedule.isWorkingDay(date.getDayOfWeek()) && !holidays.contains(date);
    }

    /** The n-th working day before today (n = 1 is the last one). */
    LocalDate back(int n) {
        return step(today, n, -1);
    }

    /** The n-th working day after today. */
    LocalDate ahead(int n) {
        return step(today, n, 1);
    }

    /**
     * The first and last of {@code count} consecutive working days starting at {@code start}. Leave may not cross
     * 31 December, so a span that would is moved: past spans end on the year's last working day, future spans
     * start on the next year's first one.
     */
    LocalDate[] span(LocalDate start, int count) {
        LocalDate end = step(start, count - 1, 1);
        if (end.getYear() == start.getYear()) {
            return new LocalDate[] {start, end};
        }
        if (start.isBefore(today)) {
            LocalDate last = step(LocalDate.of(start.getYear() + 1, 1, 1), 1, -1);
            return new LocalDate[] {step(last, count - 1, -1), last};
        }
        LocalDate first = step(LocalDate.of(start.getYear(), 12, 31), 1, 1);
        return new LocalDate[] {first, step(first, count - 1, 1)};
    }

    /** The most recent Saturday at least two days ago. */
    LocalDate recentSaturday() {
        LocalDate date = today.minusDays(2);
        while (date.getDayOfWeek() != DayOfWeek.SATURDAY) {
            date = date.minusDays(1);
        }
        return date;
    }

    Instant at(LocalDate date, LocalTime time) {
        return ZonedDateTime.of(date, time, zone).toInstant();
    }

    /** A wall-clock time between {@code from} and {@code from + spreadMinutes}, with random seconds. */
    LocalTime around(LocalTime from, int spreadMinutes) {
        return from.plusMinutes(random.nextInt(spreadMinutes + 1)).plusSeconds(random.nextInt(60));
    }

    private LocalDate step(LocalDate from, int n, int direction) {
        LocalDate date = from;
        for (int found = 0; found < n; ) {
            date = date.plusDays(direction);
            if (isWorkingDay(date)) {
                found++;
            }
        }
        return date;
    }
}
