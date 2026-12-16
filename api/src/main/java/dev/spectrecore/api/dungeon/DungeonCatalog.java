package dev.spectrecore.api.dungeon;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Optional;

public interface DungeonCatalog {
    DungeonCatalogSnapshot snapshot();

    default Optional<DungeonDefinition> find(NamespacedId dungeonId) {
        return Optional.ofNullable(snapshot().dungeons().get(dungeonId));
    }
}
