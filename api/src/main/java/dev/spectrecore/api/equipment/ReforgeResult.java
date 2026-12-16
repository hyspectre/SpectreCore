package dev.spectrecore.api.equipment;

import dev.spectrecore.api.item.ItemInstance;
import java.util.Objects;
import java.util.Optional;

public record ReforgeResult(ReforgeStatus status, Optional<ItemInstance> equipment) {
    public ReforgeResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(equipment, "equipment");
        if ((status == ReforgeStatus.APPLIED) != equipment.isPresent()) {
            throw new IllegalArgumentException("Only successful reforge results contain equipment");
        }
    }
}
