package com.leavedesk.demo;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.LoginRateLimiter;
import com.leavedesk.common.testsupport.DatabaseResetter;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.common.time.SettableClock;

/**
 * Hooks for the Playwright suite: return to a known database state and move the server clock. The bean exists only
 * under the e2e profile, which {@code ProfileGuard} refuses to combine with prod.
 */
@RestController
@RequestMapping("/api/test")
@Profile("e2e")
class E2eSupportController {

    private final DatabaseResetter resetter;
    private final DemoSeeder seeder;
    private final SettableClock clock;
    private final OrgTime time;
    private final LoginRateLimiter rateLimiter;
    private final String demoPassword;

    E2eSupportController(DatabaseResetter resetter, DemoSeeder seeder, SettableClock clock, OrgTime time,
            LoginRateLimiter rateLimiter, @Value("${app.demo.password:}") String demoPassword) {
        this.resetter = resetter;
        this.seeder = seeder;
        this.clock = clock;
        this.time = time;
        this.rateLimiter = rateLimiter;
        this.demoPassword = demoPassword;
    }

    record ResetRequest(boolean seedDemo, Instant now) {
    }

    record ClockRequest(Instant now) {
    }

    /** Empties every table, restores reference data, optionally pins the clock, then seeds the demo organisation. */
    @PostMapping("/reset")
    ResponseEntity<Void> reset(@RequestBody ResetRequest request) {
        clock.reset();
        if (request.now() != null) {
            clock.set(request.now());
        }
        resetter.reset();
        rateLimiter.clear();
        time.refresh();
        if (request.seedDemo()) {
            seeder.seed(demoPassword);
        }
        return ResponseEntity.noContent().build();
    }

    /** Pins the server clock to {@code now}, or returns it to real time when {@code now} is null. */
    @PostMapping("/clock")
    ResponseEntity<Void> clock(@RequestBody ClockRequest request) {
        if (request.now() == null) {
            clock.reset();
        } else {
            clock.set(request.now());
        }
        return ResponseEntity.noContent().build();
    }
}
