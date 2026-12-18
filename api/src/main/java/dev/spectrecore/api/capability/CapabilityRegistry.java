package dev.spectrecore.api.capability;

import dev.spectrecore.api.id.NamespacedId;

/** Mutable capability publication contract backed by immutable snapshots. */
public interface CapabilityRegistry {
    CapabilitySnapshot snapshot();

    CapabilitySnapshot setStatus(NamespacedId capabilityId, CapabilityStatus status);

    CapabilitySnapshot remove(NamespacedId capabilityId);
}
