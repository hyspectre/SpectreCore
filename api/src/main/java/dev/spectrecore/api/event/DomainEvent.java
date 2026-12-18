package dev.spectrecore.api.event;

import java.time.Instant;

/** Marker contract for immutable facts emitted by framework domains. */
public interface DomainEvent {
    Instant occurredAt();
}
