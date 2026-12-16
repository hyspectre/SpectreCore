package dev.spectrecore.api.activity;

import java.util.Objects;
import java.util.UUID;

public record ActivityRunId(UUID value) {
    public ActivityRunId {
        Objects.requireNonNull(value, "value");
    }

    public static ActivityRunId create() {
        return new ActivityRunId(UUID.randomUUID());
    }
}
