package dev.spectrecore.events;

import dev.spectrecore.api.event.DomainEvent;
import dev.spectrecore.api.event.EventBus;
import dev.spectrecore.api.event.Subscription;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Thread-safe synchronous event bus.
 *
 * Matching listeners run in global registration order. Publication runs on the caller's
 * thread. Runtime exceptions from listeners are isolated and delegated to the error handler.
 */
public final class DefaultEventBus implements EventBus {
    private final CopyOnWriteArrayList<Listener<?>> listeners = new CopyOnWriteArrayList<>();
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
        listeners.add(registration);
        return () -> listeners.remove(registration);
    }

    @Override
    public void publish(DomainEvent event) {
        Objects.requireNonNull(event, "event");
        for (Listener<?> listener : listeners) {
            if (listener.eventType().isInstance(event)) {
                dispatch(listener, event);
            }
        }
    }

    private <E extends DomainEvent> void dispatch(Listener<E> listener, DomainEvent event) {
        try {
            listener.consumer().accept(listener.eventType().cast(event));
        } catch (RuntimeException failure) {
            try {
                errorHandler.onFailure(event, failure);
            } catch (RuntimeException handlerFailure) {
                failure.addSuppressed(handlerFailure);
                Thread current = Thread.currentThread();
                current.getUncaughtExceptionHandler().uncaughtException(current, failure);
            }
        }
    }

    private record Listener<E extends DomainEvent>(
            Class<E> eventType, Consumer<? super E> consumer) {
    }
}
