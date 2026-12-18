package dev.spectrecore.api.production;

public enum CraftingPlanStatus {
    SUCCESS,
    INVALID_CRAFT_COUNT,
    INVALID_RECIPE,
    INVALID_INVENTORY,
    INSUFFICIENT_INGREDIENTS,
    NO_SPACE,
    CONFLICT
}
