package dev.spectrecore.api.dungeon;

import java.util.Objects;
import java.util.UUID;

public record DungeonRunId(UUID value) {
    public DungeonRunId {
        Objects.requireNonNull(value, "value");
    }

    public static DungeonRunId create() {
        return new DungeonRunId(UUID.randomUUID());
    }
}
