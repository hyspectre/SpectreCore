package dev.spectrecore.api.dungeon;

import java.util.Objects;
import java.util.Optional;

public record DungeonRunResult(
        DungeonOperationStatus status, Optional<DungeonRunSnapshot> run) {
    public DungeonRunResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(run, "run");
        if (status == DungeonOperationStatus.SUCCESS && run.isEmpty()) {
            throw new IllegalArgumentException("Successful dungeon operation requires a run snapshot");
        }
    }
}
