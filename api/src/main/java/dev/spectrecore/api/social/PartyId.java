package dev.spectrecore.api.social;

import java.util.Objects;
import java.util.UUID;

public record PartyId(UUID value) implements Comparable<PartyId> {
    public PartyId {
        Objects.requireNonNull(value, "value");
    }

    public static PartyId create() {
        return new PartyId(UUID.randomUUID());
    }

    @Override
    public int compareTo(PartyId other) {
        return value.compareTo(Objects.requireNonNull(other, "other").value);
    }
}
