package dev.spectrecore.api.equipment;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Objects;

public record ReforgeStoneDefinition(NamespacedId itemId, NamespacedId reforgeId) {
    public ReforgeStoneDefinition {
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(reforgeId, "reforgeId");
    }
}
