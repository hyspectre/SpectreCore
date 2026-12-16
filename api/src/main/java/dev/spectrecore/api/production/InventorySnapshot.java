package dev.spectrecore.api.production;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemInstance;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record InventorySnapshot(
        PlayerId playerId, long revision, List<Optional<ItemInstance>> slots) {
    public InventorySnapshot {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(slots, "slots");
        if (revision < 0 || slots.isEmpty() || slots.size() > 256) {
            throw new IllegalArgumentException("Invalid inventory snapshot bounds");
        }
        slots = List.copyOf(slots);
        slots.forEach(slot -> Objects.requireNonNull(slot, "inventory slot"));
    }
}
