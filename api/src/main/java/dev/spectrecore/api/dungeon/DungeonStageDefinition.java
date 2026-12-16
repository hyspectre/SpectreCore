package dev.spectrecore.api.dungeon;

import dev.spectrecore.api.id.NamespacedId;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record DungeonStageDefinition(NamespacedId id, List<DungeonObjectiveDefinition> objectives) {
    public DungeonStageDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(objectives, "objectives");
        objectives = List.copyOf(objectives);
        if (objectives.isEmpty() || objectives.size() > 64) {
            throw new IllegalArgumentException("Dungeon stage must contain 1 to 64 objectives");
        }
        Set<NamespacedId> ids = new HashSet<>();
        for (DungeonObjectiveDefinition objective : objectives) {
            Objects.requireNonNull(objective, "objective");
            if (!ids.add(objective.id())) {
                throw new IllegalArgumentException("Duplicate dungeon objective ID: " + objective.id());
            }
        }
    }
}
