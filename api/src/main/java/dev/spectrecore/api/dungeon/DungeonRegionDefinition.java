package dev.spectrecore.api.dungeon;

import java.util.Objects;

/** Identifies the WorldGuard region that bounds a dungeon in an existing world. */
public record DungeonRegionDefinition(String worldName, String regionId) {
    public DungeonRegionDefinition {
        Objects.requireNonNull(worldName, "worldName");
        Objects.requireNonNull(regionId, "regionId");
        if (worldName.isBlank() || worldName.length() > 128 || !worldName.equals(worldName.trim())) {
            throw new IllegalArgumentException("Dungeon world name must contain 1 to 128 characters");
        }
        if (regionId.isBlank() || regionId.length() > 128 || !regionId.equals(regionId.trim())) {
            throw new IllegalArgumentException("WorldGuard region ID must contain 1 to 128 characters");
        }
    }
}
