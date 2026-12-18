package dev.spectrecore.api.adventure;

import dev.spectrecore.api.id.NamespacedId;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record QuestDefinition(NamespacedId id, List<QuestObjectiveDefinition> objectives) {
    public QuestDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(objectives, "objectives");
        objectives = List.copyOf(objectives);
        if (objectives.isEmpty() || objectives.size() > 64) {
            throw new IllegalArgumentException("Quest must contain 1 to 64 objectives");
        }
        Set<NamespacedId> ids = new HashSet<>();
        for (QuestObjectiveDefinition objective : objectives) {
            Objects.requireNonNull(objective, "objective");
            if (!ids.add(objective.id())) {
                throw new IllegalArgumentException("Duplicate quest objective ID: " + objective.id());
            }
        }
    }
}
