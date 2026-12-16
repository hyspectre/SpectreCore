package dev.spectrecore.api.event;

import java.util.function.Consumer;

/** Typed event publication and subscription contract. */
public interface EventBus {
    <E extends DomainEvent> Subscription subscribe(Class<E> eventType, Consumer<? super E> listener);

    void publish(DomainEvent event);
}
