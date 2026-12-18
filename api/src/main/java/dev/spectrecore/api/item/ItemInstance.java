package dev.spectrecore.api.item;

import dev.spectrecore.api.id.NamespacedId;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** Runtime item value. Unique instance identity is separate from its definition ID. */
public record ItemInstance(
        NamespacedId definitionId,
        int amount,
        Optional<UUID> instanceId,
        Map<String, String> data) {
    public ItemInstance {
        Objects.requireNonNull(definitionId, "definitionId");
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(data, "data");
        if (amount < 1) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (instanceId.isPresent() && amount != 1) {
            throw new IllegalArgumentException("Unique item instances must have amount one");
        }
        TreeMap<String, String> copy = new TreeMap<>();
        data.forEach((key, value) -> copy.put(
                Objects.requireNonNull(key, "data key"),
                Objects.requireNonNull(value, "data value")));
        data = Collections.unmodifiableMap(copy);
    }

    public static ItemInstance stack(NamespacedId definitionId, int amount) {
        return new ItemInstance(definitionId, amount, Optional.empty(), Map.of());
    }

    public static ItemInstance unique(NamespacedId definitionId, UUID instanceId) {
        return new ItemInstance(definitionId, 1,
                Optional.of(Objects.requireNonNull(instanceId, "instanceId")), Map.of());
    }
}
