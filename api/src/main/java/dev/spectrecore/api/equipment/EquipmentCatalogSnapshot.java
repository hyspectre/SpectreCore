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
        TreeMap<NamespacedId, ReforgeDefinition> reforgeCopy = new TreeMap<>();
        reforges.forEach((id, reforge) -> {
            Objects.requireNonNull(id, "reforge id");
            Objects.requireNonNull(reforge, "reforge");
            if (!id.equals(reforge.id())) {
                throw new IllegalArgumentException("Reforge catalog key does not match definition ID");
            }
            reforgeCopy.put(id, reforge);
        });
        TreeMap<NamespacedId, ReforgeStoneDefinition> stoneCopy = new TreeMap<>();
        stonesByItem.forEach((itemId, stone) -> {
            Objects.requireNonNull(itemId, "stone item ID");
            Objects.requireNonNull(stone, "stone");
            if (!itemId.equals(stone.itemId())) {
                throw new IllegalArgumentException("Reforge stone catalog key does not match item ID");
            }
            stoneCopy.put(itemId, stone);
        });
        reforges = Collections.unmodifiableMap(reforgeCopy);
        stonesByItem = Collections.unmodifiableMap(stoneCopy);
    }
}
