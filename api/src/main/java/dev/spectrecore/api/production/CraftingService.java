package dev.spectrecore.api.production;

import dev.spectrecore.api.item.ItemCatalog;

public interface CraftingService {
    CraftingPlan plan(
            RecipeDefinition recipe, InventorySnapshot inventory, int crafts, ItemCatalog itemCatalog);
}
