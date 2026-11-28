package com.leavedesk.common.time;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Server-controlled time in the organisation's time zone. Attendance dates, "today" and leave back-dating all use
 * this, never the client's clock or the JVM default zone.
 */
@Component
public class OrgTime {

    private final Clock clock;
    private final JdbcClient jdbc;
    private volatile ZoneId zone;

    public OrgTime(Clock clock, JdbcClient jdbc) {
        this.clock = clock;
        this.jdbc = jdbc;
    }

    public Instant now() {
        return clock.instant();
    }

    public ZoneId zone() {
        ZoneId current = zone;
        if (current == null) {
            current = ZoneId.of(jdbc.sql("SELECT timezone FROM org_setting WHERE id = 1").query(String.class).single());
            zone = current;
        }
        return current;
    }

    public LocalDate today() {
        return dateOf(now());
    }

    public LocalDate dateOf(Instant instant) {
        return instant.atZone(zone()).toLocalDate();
    }

    public ZonedDateTime zoned(Instant instant) {
        return instant.atZone(zone());
    }

    /** Call after the organisation's time zone changes. */
    public void refresh() {
        zone = null;
    }
}
