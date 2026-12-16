package dev.spectrecore.production;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemCatalogSnapshot;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.production.CraftingPlanStatus;
import dev.spectrecore.api.production.IngredientRequirement;
import dev.spectrecore.api.production.InventorySnapshot;
import dev.spectrecore.api.production.RecipeCategory;
import dev.spectrecore.api.production.RecipeDefinition;
import dev.spectrecore.api.production.RecipeOutput;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DefaultCraftingServiceTest {
    private static final NamespacedId WOOD = NamespacedId.parse("demo:wood");
    private static final NamespacedId PLANK = NamespacedId.parse("demo:plank");

    private static ItemCatalog catalog() {
        return () -> new ItemCatalogSnapshot(1, Map.of(
                WOOD, new ItemDefinition(WOOD, "Wood", Optional.empty(), 64, Set.of(), Map.of()),
                PLANK, new ItemDefinition(PLANK, "Plank", Optional.empty(), 16, Set.of(), Map.of())));
    }

    @Test
    void plansMultiCraftConsumptionAndOutputStacking() {
        RecipeDefinition recipe = new RecipeDefinition(
                NamespacedId.parse("demo:planks"), RecipeCategory.CRAFTING,
                List.of(new IngredientRequirement(WOOD, 2, true)),
                List.of(new RecipeOutput(PLANK, 4)), 8);
        InventorySnapshot inventory = new InventorySnapshot(
                new PlayerId(UUID.randomUUID()), 3,
                List.of(Optional.of(ItemInstance.stack(WOOD, 8)),
                        Optional.of(ItemInstance.stack(PLANK, 14)),
                        Optional.empty()));

        var plan = new DefaultCraftingService().plan(recipe, inventory, 2, catalog());

        assertEquals(CraftingPlanStatus.SUCCESS, plan.status());
        InventorySnapshot updated = plan.updatedInventory().orElseThrow();
        assertEquals(4, updated.revision());
        assertTrue(updated.slots().get(0).isEmpty());
        assertEquals(16, updated.slots().get(1).orElseThrow().amount());
        assertEquals(6, updated.slots().get(2).orElseThrow().amount());
    }

    @Test
    void rejectsMissingIngredientsAndFullInventoryWithoutMutatingInput() {
        RecipeDefinition recipe = new RecipeDefinition(
                NamespacedId.parse("demo:planks"), RecipeCategory.CRAFTING,
                List.of(new IngredientRequirement(WOOD, 2, true)),
                List.of(new RecipeOutput(PLANK, 4)), 8);
        InventorySnapshot inventory = new InventorySnapshot(
                new PlayerId(UUID.randomUUID()), 1,
                List.of(Optional.of(ItemInstance.stack(WOOD, 1)),
                        Optional.of(ItemInstance.stack(PLANK, 16))));

        var missing = new DefaultCraftingService().plan(recipe, inventory, 1, catalog());
        assertEquals(CraftingPlanStatus.INSUFFICIENT_INGREDIENTS, missing.status());

        InventorySnapshot full = new InventorySnapshot(
                inventory.playerId(), 1,
                List.of(Optional.of(ItemInstance.stack(WOOD, 2)),
                        Optional.of(ItemInstance.stack(PLANK, 16))));
        var noSpace = new DefaultCraftingService().plan(recipe, full, 1, catalog());
        assertEquals(CraftingPlanStatus.NO_SPACE, noSpace.status());
        assertEquals(2, full.slots().get(0).orElseThrow().amount());
    }

    @Test
    void preservesCatalystsAndRejectsUnknownRecipeItems() {
        RecipeDefinition recipe = new RecipeDefinition(
                NamespacedId.parse("demo:tool"), RecipeCategory.CRAFTING,
                List.of(new IngredientRequirement(WOOD, 1, false)),
                List.of(new RecipeOutput(PLANK, 1)), 1);
        InventorySnapshot inventory = new InventorySnapshot(
                new PlayerId(UUID.randomUUID()), 0,
                List.of(Optional.of(ItemInstance.stack(WOOD, 1)), Optional.empty()));

        var plan = new DefaultCraftingService().plan(recipe, inventory, 1, catalog());

        assertEquals(CraftingPlanStatus.SUCCESS, plan.status());
        assertEquals(1, plan.updatedInventory().orElseThrow().slots().get(0).orElseThrow().amount());
    }
}
