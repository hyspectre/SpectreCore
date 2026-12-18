package dev.spectrecore.api.cooldown;

import java.time.Duration;
import java.util.Objects;

public record CooldownResult(CooldownStatus status, Duration remaining) {
    public CooldownResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(remaining, "remaining");
        if (remaining.isNegative()) {
            throw new IllegalArgumentException("remaining must not be negative");
        }
        if (status != CooldownStatus.ACTIVE && !remaining.isZero()) {
            throw new IllegalArgumentException("Only active cooldowns can have remaining time");
        }
    }

    public boolean acquired() {
        return status == CooldownStatus.ACQUIRED;
    }
}
