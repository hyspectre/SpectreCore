package dev.spectrecore.api.event;

/** Handle used to release an event listener deterministically. */
@FunctionalInterface
public interface Subscription extends AutoCloseable {
    @Override
    void close();
}
