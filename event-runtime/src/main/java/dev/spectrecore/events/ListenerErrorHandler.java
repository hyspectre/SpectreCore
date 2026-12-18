package dev.spectrecore.events;

import dev.spectrecore.api.event.DomainEvent;

/** Receives listener failures so one faulty subscriber cannot block later listeners. */
@FunctionalInterface
public interface ListenerErrorHandler {
    void onFailure(DomainEvent event, Throwable failure);
}
