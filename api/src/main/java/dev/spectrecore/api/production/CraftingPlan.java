package dev.spectrecore.api.production;

import java.util.Objects;
import java.util.Optional;

public record CraftingPlan(
        CraftingPlanStatus status,
        int crafts,
        Optional<InventorySnapshot> updatedInventory,
        String detail) {
    public CraftingPlan {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(updatedInventory, "updatedInventory");
        Objects.requireNonNull(detail, "detail");
        if ((status == CraftingPlanStatus.SUCCESS) != updatedInventory.isPresent()) {
            throw new IllegalArgumentException("Only successful plans contain an updated inventory");
        }
    }
}
