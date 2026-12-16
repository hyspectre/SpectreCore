package dev.spectrecore.events;

import dev.spectrecore.api.event.DomainEvent;
import dev.spectrecore.api.event.EventBus;
import dev.spectrecore.api.event.Subscription;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Thread-safe synchronous event bus.
 *
 * Listener order is registration order for each event type. Listener failures are isolated
 * and delegated to the configured error handler. Publication runs on the caller's thread.
 */
public final class DefaultEventBus implements EventBus {
    private final ConcurrentHashMap<Class<?>, CopyOnWriteArrayList<Listener<?>>> listeners =
            new ConcurrentHashMap<>();
    private final ListenerErrorHandler errorHandler;

    public DefaultEventBus(ListenerErrorHandler errorHandler) {
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
    }

    @Override
    public <E extends DomainEvent> Subscription subscribe(
            Class<E> eventType, Consumer<? super E> listener) {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(listener, "listener");
        Listener<E> registration = new Listener<>(eventType, listener);
        listeners.computeIfAbsent(eventType, ignored -> new CopyOnWriteArrayList<>()).add(registration);
        return () -> remove(eventType, registration);
    }

    @Override
    public void publish(DomainEvent event) {
        Objects.requireNonNull(event, "event");
        for (var entry : listeners.entrySet()) {
            if (entry.getKey().isInstance(event)) {
                for (Listener<?> listener : entry.getValue()) {
                    dispatch(listener, event);
                }
            }
        }
    }

    private <E extends DomainEvent> void dispatch(Listener<E> listener, DomainEvent event) {
        try {
            listener.consumer().accept(listener.eventType().cast(event));
        } catch (Throwable failure) {
            try {
                errorHandler.onFailure(event, failure);
            } catch (Throwable handlerFailure) {
                failure.addSuppressed(handlerFailure);
                Thread current = Thread.currentThread();
                current.getUncaughtExceptionHandler().uncaughtException(current, failure);
            }
        }
    }

    private <E extends DomainEvent> void remove(Class<E> eventType, Listener<E> listener) {
        CopyOnWriteArrayList<Listener<?>> registrations = listeners.get(eventType);
        if (registrations == null) {
            return;
        }
        registrations.remove(listener);
        if (registrations.isEmpty()) {
            listeners.remove(eventType, registrations);
        }
    }

    private record Listener<E extends DomainEvent>(
            Class<E> eventType, Consumer<? super E> consumer) {
    }
}
