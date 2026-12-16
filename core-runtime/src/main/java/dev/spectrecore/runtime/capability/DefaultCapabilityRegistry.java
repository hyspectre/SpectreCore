package dev.spectrecore.runtime.capability;

import dev.spectrecore.api.capability.CapabilityRegistry;
import dev.spectrecore.api.capability.CapabilitySnapshot;
import dev.spectrecore.api.capability.CapabilityStatus;
import dev.spectrecore.api.id.NamespacedId;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/** Lock-free publisher of immutable capability snapshots. */
public final class DefaultCapabilityRegistry implements CapabilityRegistry {
    private final AtomicReference<CapabilitySnapshot> current =
            new AtomicReference<>(CapabilitySnapshot.empty());

    @Override
    public CapabilitySnapshot snapshot() {
        return current.get();
    }

    @Override
    public CapabilitySnapshot setStatus(NamespacedId capabilityId, CapabilityStatus status) {
        Objects.requireNonNull(capabilityId, "capabilityId");
        Objects.requireNonNull(status, "status");
        return update(capabilityId, status, false);
    }

    @Override
    public CapabilitySnapshot remove(NamespacedId capabilityId) {
        Objects.requireNonNull(capabilityId, "capabilityId");
        return update(capabilityId, null, true);
    }

    private CapabilitySnapshot update(
            NamespacedId capabilityId, CapabilityStatus status, boolean remove) {
        while (true) {
            CapabilitySnapshot observed = current.get();
            Map<NamespacedId, CapabilityStatus> next = new HashMap<>(observed.statuses());
            if (remove) {
                next.remove(capabilityId);
            } else {
                next.put(capabilityId, status);
            }
            CapabilitySnapshot replacement = new CapabilitySnapshot(
                    Math.incrementExact(observed.generation()), next);
            if (current.compareAndSet(observed, replacement)) {
                return replacement;
            }
        }
    }
}
