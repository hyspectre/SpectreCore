package dev.spectrecore.api.loot;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Objects;

/** Weighted item outcome with an inclusive quantity range. */
public record LootEntry(NamespacedId itemId, long weight, int minimumAmount, int maximumAmount) {
    public LootEntry {
        Objects.requireNonNull(itemId, "itemId");
        if (weight < 1) {
            throw new IllegalArgumentException("weight must be positive");
        }
        if (minimumAmount < 1 || maximumAmount < minimumAmount || maximumAmount > 10_000) {
            throw new IllegalArgumentException("Invalid loot quantity range");
        }
    }
}
