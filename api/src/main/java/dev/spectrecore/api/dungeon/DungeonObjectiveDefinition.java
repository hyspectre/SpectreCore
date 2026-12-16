package dev.spectrecore.api.dungeon;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Objects;

public record DungeonObjectiveDefinition(
        NamespacedId id, NamespacedId eventType, NamespacedId targetId, long requiredAmount) {
    public DungeonObjectiveDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(targetId, "targetId");
        if (requiredAmount < 1 || requiredAmount > 1_000_000_000_000L) {
            throw new IllegalArgumentException("requiredAmount must be positive and bounded");
        }
    }
}
