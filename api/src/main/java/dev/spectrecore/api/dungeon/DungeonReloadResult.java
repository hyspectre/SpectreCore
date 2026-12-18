package dev.spectrecore.api.dungeon;

import java.util.List;
import java.util.Objects;

public record DungeonReloadResult(
        boolean successful, DungeonCatalogSnapshot snapshot, List<String> errors) {
    public DungeonReloadResult {
        Objects.requireNonNull(snapshot, "snapshot");
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (successful && !errors.isEmpty()) {
            throw new IllegalArgumentException("Successful dungeon reload cannot contain errors");
        }
    }
}
