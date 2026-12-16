package dev.spectrecore.api.equipment;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record EquipmentCatalogSnapshot(
        long generation,
        Map<NamespacedId, ReforgeDefinition> reforges,
        Map<NamespacedId, ReforgeStoneDefinition> stonesByItem) {
    public EquipmentCatalogSnapshot {
        if (generation < 0) {
            throw new IllegalArgumentException("generation must be non-negative");
        }
        Objects.requireNonNull(reforges, "reforges");
        Objects.requireNonNull(stonesByItem, "stonesByItem");
        reforges = Collections.unmodifiableMap(new TreeMap<>(reforges));
        stonesByItem = Collections.unmodifiableMap(new TreeMap<>(stonesByItem));
    }
}
