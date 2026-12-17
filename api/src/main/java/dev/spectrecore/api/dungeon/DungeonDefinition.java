package dev.spectrecore.api.dungeon;

import dev.spectrecore.api.id.NamespacedId;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record DungeonDefinition(
        NamespacedId id,
        int minimumPartySize,
        int maximumPartySize,
        Duration maximumDuration,
        List<DungeonStageDefinition> stages,
        DungeonRegionDefinition region) {
    public DungeonDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(maximumDuration, "maximumDuration");
        Objects.requireNonNull(stages, "stages");
        Objects.requireNonNull(region, "region");
        stages = List.copyOf(stages);
        if (minimumPartySize < 1 || maximumPartySize < minimumPartySize || maximumPartySize > 32) {
            throw new IllegalArgumentException("Invalid dungeon party size bounds");
        }
        if (maximumDuration.isZero() || maximumDuration.isNegative()
                || maximumDuration.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("Dungeon duration must be between 0 and 24 hours");
        }
        if (stages.isEmpty() || stages.size() > 32) {
            throw new IllegalArgumentException("Dungeon must contain 1 to 32 stages");
        }
        Set<NamespacedId> stageIds = new HashSet<>();
        Set<NamespacedId> objectiveIds = new HashSet<>();
        for (DungeonStageDefinition stage : stages) {
            Objects.requireNonNull(stage, "stage");
            if (!stageIds.add(stage.id())) {
                throw new IllegalArgumentException("Duplicate dungeon stage ID: " + stage.id());
            }
            for (DungeonObjectiveDefinition objective : stage.objectives()) {
                if (!objectiveIds.add(objective.id())) {
                    throw new IllegalArgumentException("Duplicate dungeon objective ID: " + objective.id());
                }
            }
        }
    }
}
