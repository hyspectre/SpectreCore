package dev.spectrecore.api.storage;

import java.util.Objects;
import java.util.Optional;

/** Expected value precondition for an atomic multi-record storage operation. */
public record StorageCondition(StorageKey key, Optional<StorageValue> expected) {
    public StorageCondition {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(expected, "expected");
    }
}
