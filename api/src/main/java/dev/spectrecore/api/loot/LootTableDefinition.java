package dev.spectrecore.api.loot;

import dev.spectrecore.api.id.NamespacedId;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable weighted loot table definition. */
public record LootTableDefinition(NamespacedId id, int rolls, List<LootEntry> entries) {
    public LootTableDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(entries, "entries");
        if (rolls < 1 || rolls > 100) {
            throw new IllegalArgumentException("rolls must be between 1 and 100");
        }
        entries = List.copyOf(entries);
        if (entries.isEmpty() || entries.size() > 1_024) {
            throw new IllegalArgumentException("Loot table must contain 1 to 1024 entries");
        }
        Set<NamespacedId> itemIds = new HashSet<>();
        long totalWeight = 0;
        for (LootEntry entry : entries) {
            Objects.requireNonNull(entry, "entry");
            if (!itemIds.add(entry.itemId())) {
                throw new IllegalArgumentException("Duplicate loot item entry: " + entry.itemId());
            }
            totalWeight = Math.addExact(totalWeight, entry.weight());
        }
        if (totalWeight < 1) {
            throw new IllegalArgumentException("Loot table total weight must be positive");
        }
    }

    public long totalWeight() {
        long total = 0;
        for (LootEntry entry : entries) {
            total = Math.addExact(total, entry.weight());
        }
        return total;
    }
}
