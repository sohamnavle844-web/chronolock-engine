package com.chronolock.engine.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple in-memory brute-force protection for login attempts.
 * Locks a username for 15 minutes after 5 failed attempts within a 15-minute window.
 * State is per-instance and resets on application restart.
 */
@Component
public class LoginAttemptService {

    static final int MAX_ATTEMPTS = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);
    static final Duration LOCKOUT_DURATION = Duration.ofMinutes(15);

    private final Clock clock;
    private final ConcurrentHashMap<String, AttemptRecord> attempts = new ConcurrentHashMap<>();

    public LoginAttemptService() {
        this(Clock.systemUTC());
    }

    LoginAttemptService(Clock clock) {
        this.clock = clock;
    }

    public boolean isBlocked(String normalizedUsername) {
        if (normalizedUsername == null || normalizedUsername.isBlank()) {
            return false;
        }
        AttemptRecord record = attempts.get(normalizedUsername);
        if (record == null || record.lockedUntil() == null) {
            return false;
        }
        Instant now = Instant.now(clock);
        if (now.isBefore(record.lockedUntil())) {
            return true;
        }
        attempts.remove(normalizedUsername, record);
        return false;
    }

    public void recordFailure(String normalizedUsername) {
        if (normalizedUsername == null || normalizedUsername.isBlank()) {
            return;
        }
        Instant now = Instant.now(clock);
        attempts.compute(normalizedUsername, (key, existing) -> {
            if (existing == null || existing.isExpired(now)) {
                return new AttemptRecord(1, now, null);
            }
            if (existing.lockedUntil() != null && now.isBefore(existing.lockedUntil())) {
                return existing;
            }
            int updatedFailures = existing.failures() + 1;
            Instant lockedUntil = updatedFailures >= MAX_ATTEMPTS ? now.plus(LOCKOUT_DURATION) : null;
            return new AttemptRecord(updatedFailures, existing.firstFailureAt(), lockedUntil);
        });
    }

    public void recordSuccess(String normalizedUsername) {
        if (normalizedUsername == null || normalizedUsername.isBlank()) {
            return;
        }
        attempts.remove(normalizedUsername);
    }

    private record AttemptRecord(int failures, Instant firstFailureAt, Instant lockedUntil) {
        boolean isExpired(Instant now) {
            if (lockedUntil != null) {
                return !now.isBefore(lockedUntil);
            }
            return now.isAfter(firstFailureAt.plus(WINDOW));
        }
    }
}
