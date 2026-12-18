package dev.spectrecore.api.production;

import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemInstance;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public record InventorySnapshot(
        PlayerId playerId,
        long revision,
        List<Optional<ItemInstance>> slots,
        Set<Integer> opaqueSlots) {
    public InventorySnapshot {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(slots, "slots");
        Objects.requireNonNull(opaqueSlots, "opaqueSlots");
        if (revision < 0 || slots.isEmpty() || slots.size() > 256) {
            throw new IllegalArgumentException("Invalid inventory snapshot bounds");
        }
        slots = List.copyOf(slots);
        slots.forEach(slot -> Objects.requireNonNull(slot, "inventory slot"));
        opaqueSlots = Set.copyOf(opaqueSlots);
        for (Integer index : opaqueSlots) {
            if (index == null || index < 0 || index >= slots.size() || slots.get(index).isPresent()) {
                throw new IllegalArgumentException("Opaque slots must reference empty in-range slots");
            }
        }
    }

    public InventorySnapshot(PlayerId playerId, long revision, List<Optional<ItemInstance>> slots) {
        this(playerId, revision, slots, Set.of());
    }
}
