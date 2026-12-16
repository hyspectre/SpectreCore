package dev.spectrecore.api.dungeon;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record DungeonCatalogSnapshot(long generation, Map<NamespacedId, DungeonDefinition> dungeons) {
    public DungeonCatalogSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(dungeons, "dungeons");
        TreeMap<NamespacedId, DungeonDefinition> copy = new TreeMap<>();
        dungeons.forEach((id, dungeon) -> {
            Objects.requireNonNull(id, "dungeon id");
            Objects.requireNonNull(dungeon, "dungeon");
            if (!id.equals(dungeon.id())) {
                throw new IllegalArgumentException("Dungeon catalog key does not match definition ID");
            }
            copy.put(id, dungeon);
        });
        dungeons = Collections.unmodifiableMap(copy);
    }
}
