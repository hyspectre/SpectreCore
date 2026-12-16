package dev.spectrecore.runtime.cooldown;

import dev.spectrecore.api.cooldown.CooldownKey;
import dev.spectrecore.api.cooldown.CooldownResult;
import dev.spectrecore.api.cooldown.CooldownService;
import dev.spectrecore.api.cooldown.CooldownStatus;
import dev.spectrecore.api.id.PlayerId;
import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/** Bounded, monotonic-time cooldown store with deterministic expiration cleanup. */
public final class DefaultCooldownService implements CooldownService {
    private static final long MAX_DURATION_NANOS = Long.MAX_VALUE / 4;
    private static final int CLEANUP_INTERVAL = 256;

    private final Map<CooldownKey, Long> deadlines = new HashMap<>();
    private final LongSupplier nanoTime;
    private final int maximumEntries;
    private int operations;

    public DefaultCooldownService(int maximumEntries, LongSupplier nanoTime) {
        if (maximumEntries < 1) {
            throw new IllegalArgumentException("maximumEntries must be positive");
        }
        this.maximumEntries = maximumEntries;
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    public DefaultCooldownService() {
        this(100_000, System::nanoTime);
    }

    @Override
    public synchronized CooldownResult acquire(CooldownKey key, Duration duration) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(duration, "duration");
        if (duration.isNegative()) {
            throw new IllegalArgumentException("Cooldown duration must not be negative");
        }
        long requestedNanos;
        try {
            requestedNanos = duration.toNanos();
        } catch (ArithmeticException failure) {
            throw new IllegalArgumentException("Cooldown duration is too large", failure);
        }
        if (requestedNanos > MAX_DURATION_NANOS) {
            throw new IllegalArgumentException("Cooldown duration exceeds supported maximum");
        }

        long now = nanoTime.getAsLong();
        Long existingDeadline = deadlines.get(key);
        if (existingDeadline != null) {
            long remaining = existingDeadline - now;
            if (remaining > 0) {
                return new CooldownResult(CooldownStatus.ACTIVE, Duration.ofNanos(remaining));
            }
            deadlines.remove(key);
        }

        if (requestedNanos == 0) {
            return new CooldownResult(CooldownStatus.ACQUIRED, Duration.ZERO);
        }
        if (deadlines.size() >= maximumEntries) {
            removeExpired(now);
            if (deadlines.size() >= maximumEntries) {
                return new CooldownResult(CooldownStatus.CAPACITY_REACHED, Duration.ZERO);
            }
        }

        deadlines.put(key, now + requestedNanos);
        if (++operations % CLEANUP_INTERVAL == 0) {
            removeExpired(now);
        }
        return new CooldownResult(CooldownStatus.ACQUIRED, Duration.ZERO);
    }

    @Override
    public synchronized Duration remaining(CooldownKey key) {
        Objects.requireNonNull(key, "key");
        Long deadline = deadlines.get(key);
        if (deadline == null) {
            return Duration.ZERO;
        }
        long remaining = deadline - nanoTime.getAsLong();
        if (remaining <= 0) {
            deadlines.remove(key);
            return Duration.ZERO;
        }
        return Duration.ofNanos(remaining);
    }

    @Override
    public synchronized void clear(CooldownKey key) {
        deadlines.remove(Objects.requireNonNull(key, "key"));
    }

    @Override
    public synchronized void clearPlayer(PlayerId playerId) {
        Objects.requireNonNull(playerId, "playerId");
        deadlines.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    private void removeExpired(long now) {
        Iterator<Map.Entry<CooldownKey, Long>> iterator = deadlines.entrySet().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getValue() - now <= 0) {
                iterator.remove();
            }
        }
    }
}
