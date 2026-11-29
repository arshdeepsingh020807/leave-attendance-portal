package com.leavedesk.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.leavedesk.common.time.SettableClock;

class LoginRateLimiterTest {

    private final SettableClock clock = new SettableClock();
    private LoginRateLimiter limiter;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-03-02T10:00:00Z"));
        limiter = new LoginRateLimiter(clock,
                new SecurityProperties(false, Duration.ofHours(12), Duration.ofMinutes(30), 3, Duration.ofMinutes(15), null, 4));
    }

    @Test
    @Tag("REQ-AUTH-06")
    void blocksAnEmailAfterTheLimitUntilTheOldestFailureLeavesTheWindow() {
        limiter.recordFailure("a@x.com", "1.1.1.1");
        clock.advance(Duration.ofMinutes(5));
        limiter.recordFailure("A@X.com ", "2.2.2.2");
        limiter.recordFailure("a@x.com", "3.3.3.3");
        assertThat(limiter.retryAfter("a@x.com", "9.9.9.9")).contains(Duration.ofMinutes(10));

        clock.advance(Duration.ofMinutes(10));
        assertThat(limiter.retryAfter("a@x.com", "9.9.9.9")).isEmpty();
    }

    @Test
    void addressLimitIsWiderAndIndependentOfEmail() {
        int addressLimit = 3 * LoginRateLimiter.ADDRESS_MULTIPLIER;
        for (int i = 0; i < addressLimit - 1; i++) {
            limiter.recordFailure("user" + i + "@x.com", "1.1.1.1");
        }
        assertThat(limiter.retryAfter("new@x.com", "1.1.1.1")).isEmpty();
        limiter.recordFailure("last@x.com", "1.1.1.1");
        assertThat(limiter.retryAfter("new@x.com", "1.1.1.1")).contains(Duration.ofMinutes(15));
        assertThat(limiter.retryAfter("new@x.com", "8.8.8.8")).isEmpty();
    }

    @Test
    void reportsTheLongerWaitWhenBothEmailAndAddressAreBlocked() {
        for (int i = 0; i < 3 * LoginRateLimiter.ADDRESS_MULTIPLIER; i++) {
            limiter.recordFailure("other" + i + "@x.com", "1.1.1.1");
        }
        clock.advance(Duration.ofMinutes(5));
        for (int i = 0; i < 3; i++) {
            limiter.recordFailure("a@x.com", "2.2.2.2");
        }
        assertThat(limiter.retryAfter("a@x.com", "1.1.1.1")).contains(Duration.ofMinutes(15));
        assertThat(limiter.retryAfter("b@x.com", "1.1.1.1")).contains(Duration.ofMinutes(10));
    }

    @Test
    void successClearsTheEmailCounterButNotTheAddressCounter() {
        limiter.recordFailure("a@x.com", "1.1.1.1");
        limiter.recordFailure("a@x.com", "1.1.1.1");
        limiter.recordSuccess("a@x.com");
        limiter.recordFailure("a@x.com", "1.1.1.1");
        limiter.recordFailure("a@x.com", "1.1.1.1");
        assertThat(limiter.retryAfter("a@x.com", "5.5.5.5")).isEmpty();
    }

    @Test
    void evictionDropsExpiredEntries() {
        limiter.recordFailure("a@x.com", "1.1.1.1");
        limiter.recordFailure("a@x.com", "1.1.1.1");
        limiter.recordFailure("a@x.com", "1.1.1.1");
        clock.advance(Duration.ofMinutes(16));
        limiter.recordFailure("b@x.com", "2.2.2.2");
        assertThat(limiter.trackedKeys()).isEqualTo(4);
        limiter.evictExpired();
        assertThat(limiter.trackedKeys()).isEqualTo(2);
        assertThat(limiter.retryAfter("a@x.com", "1.1.1.1")).isEmpty();
    }
}
