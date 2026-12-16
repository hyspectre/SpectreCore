package dev.spectrecore.api.capability;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/** Immutable point-in-time view of capabilities exposed by the running framework. */
public record CapabilitySnapshot(long generation, Map<NamespacedId, CapabilityStatus> statuses) {
    public CapabilitySnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(statuses, "statuses");
        TreeMap<NamespacedId, CapabilityStatus> copy = new TreeMap<>();
        statuses.forEach((id, status) -> copy.put(
                Objects.requireNonNull(id, "capability id"),
                Objects.requireNonNull(status, "capability status")));
        statuses = Collections.unmodifiableMap(copy);
    }

    public Optional<CapabilityStatus> statusOf(NamespacedId capabilityId) {
        return Optional.ofNullable(statuses.get(Objects.requireNonNull(capabilityId, "capabilityId")));
    }

    public boolean isAvailable(NamespacedId capabilityId) {
        return statusOf(capabilityId).filter(status -> status == CapabilityStatus.AVAILABLE).isPresent();
    }

    public static CapabilitySnapshot empty() {
        return new CapabilitySnapshot(0, Map.of());
    }
}
