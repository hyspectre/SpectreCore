package dev.spectrecore.api.id;

import java.util.Objects;
import java.util.UUID;

/** Unique identity used to correlate an idempotent domain transaction. */
public record TransactionId(UUID value) implements Comparable<TransactionId> {
    public TransactionId {
        Objects.requireNonNull(value, "value");
    }

    public static TransactionId create() {
        return new TransactionId(UUID.randomUUID());
    }

    public static TransactionId parse(String value) {
        return new TransactionId(UUID.fromString(Objects.requireNonNull(value, "value")));
    }

    @Override
    public int compareTo(TransactionId other) {
        return value.compareTo(Objects.requireNonNull(other, "other").value);
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
