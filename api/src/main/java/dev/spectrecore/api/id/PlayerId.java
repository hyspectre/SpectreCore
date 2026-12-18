package dev.spectrecore.api.id;

import java.util.Objects;
import java.util.UUID;

/** Stable identity for a player, independent of platform implementation types. */
public record PlayerId(UUID value) implements Comparable<PlayerId> {
    public PlayerId {
        Objects.requireNonNull(value, "value");
    }

    public static PlayerId create() {
        return new PlayerId(UUID.randomUUID());
    }

    public static PlayerId parse(String value) {
        return new PlayerId(UUID.fromString(Objects.requireNonNull(value, "value")));
    }

    @Override
    public int compareTo(PlayerId other) {
        return value.compareTo(Objects.requireNonNull(other, "other").value);
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
