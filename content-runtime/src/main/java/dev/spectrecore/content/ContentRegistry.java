package dev.spectrecore.content;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/** Publishes complete content generations through a single atomic reference swap. */
public final class ContentRegistry {
    private final AtomicReference<ContentSnapshot> current =
            new AtomicReference<>(ContentSnapshot.empty());

    public ContentSnapshot current() {
        return current.get();
    }

    public boolean install(long expectedGeneration, ContentSnapshot candidate) {
        Objects.requireNonNull(candidate, "candidate");
        if (expectedGeneration < 0 || expectedGeneration == Long.MAX_VALUE) {
            return false;
        }
        if (candidate.generation() != expectedGeneration + 1) {
            return false;
        }
        ContentSnapshot observed = current.get();
        return observed.generation() == expectedGeneration && current.compareAndSet(observed, candidate);
    }
}
