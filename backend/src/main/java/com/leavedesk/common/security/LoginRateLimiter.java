package com.leavedesk.common.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sliding-window limit on failed sign-ins, tracked separately per email and per client address so that rotating
 * addresses cannot bypass the per-account limit. State is in memory: correct for the single instance this app runs
 * as, and it resets on restart (documented in DECISIONS.md). Sign-in traffic is low, so one lock is enough.
 */
@Component
public class LoginRateLimiter {

    /** One address may serve several accounts (an office behind NAT), so it gets a wider allowance. */
    static final int ADDRESS_MULTIPLIER = 4;

    private final Clock clock;
    private final int maxAttempts;
    private final Duration window;
    private final Map<String, Deque<Instant>> failures = new HashMap<>();

    public LoginRateLimiter(Clock clock, SecurityProperties properties) {
        this.clock = clock;
        this.maxAttempts = properties.loginAttempts();
        this.window = properties.loginWindow();
    }

    /** @return how long the caller must wait, or empty if a sign-in attempt is allowed now */
    public synchronized Optional<Duration> retryAfter(String email, String address) {
        Instant now = clock.instant();
        Optional<Duration> byEmail = wait(emailKey(email), maxAttempts, now);
        Optional<Duration> byAddress = wait(addressKey(address), maxAttempts * ADDRESS_MULTIPLIER, now);
        if (byEmail.isEmpty()) {
            return byAddress;
        }
        return byAddress.isEmpty() || byEmail.get().compareTo(byAddress.get()) >= 0 ? byEmail : byAddress;
    }

    public synchronized void recordFailure(String email, String address) {
        Instant now = clock.instant();
        for (String key : new String[] {emailKey(email), addressKey(address)}) {
            failures.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(now);
        }
    }

    public synchronized void recordSuccess(String email) {
        failures.remove(emailKey(email));
    }

    @Scheduled(fixedDelay = 600_000)
    synchronized void evictExpired() {
        Instant cutoff = clock.instant().minus(window);
        failures.values().removeIf(attempts -> {
            prune(attempts, cutoff);
            return attempts.isEmpty();
        });
    }

    /** Forgets every recorded failure. Used by the e2e profile between test runs. */
    public synchronized void clear() {
        failures.clear();
    }

    synchronized int trackedKeys() {
        return failures.size();
    }

    private Optional<Duration> wait(String key, int limit, Instant now) {
        Deque<Instant> attempts = failures.get(key);
        if (attempts == null) {
            return Optional.empty();
        }
        prune(attempts, now.minus(window));
        if (attempts.size() < limit) {
            return Optional.empty();
        }
        // The caller is unblocked once enough of the oldest failures leave the window to drop below the limit.
        Instant unblocking = attempts.stream().skip(attempts.size() - limit).findFirst().orElseThrow();
        return Optional.of(Duration.between(now, unblocking.plus(window)));
    }

    private static void prune(Deque<Instant> attempts, Instant cutoff) {
        while (!attempts.isEmpty() && !attempts.peekFirst().isAfter(cutoff)) {
            attempts.removeFirst();
        }
    }

    private static String emailKey(String email) {
        return "email:" + email.trim().toLowerCase(Locale.ROOT);
    }

    private static String addressKey(String address) {
        return "ip:" + address;
    }
}
