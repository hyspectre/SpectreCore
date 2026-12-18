package dev.spectrecore.production;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.item.ItemCatalog;
import dev.spectrecore.api.item.ItemDefinition;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.production.CraftingPlan;
import dev.spectrecore.api.production.CraftingPlanStatus;
import dev.spectrecore.api.production.CraftingService;
import dev.spectrecore.api.production.IngredientRequirement;
import dev.spectrecore.api.production.InventorySnapshot;
import dev.spectrecore.api.production.RecipeDefinition;
import dev.spectrecore.api.production.RecipeOutput;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Pure crafting planner; a platform inventory provider remains responsible for committing the plan. */
public final class DefaultCraftingService implements CraftingService {
    private static final int MAX_OUTPUT_QUANTITY = 10_000;

    @Override
    public CraftingPlan plan(
            RecipeDefinition recipe, InventorySnapshot inventory, int crafts, ItemCatalog itemCatalog) {
        Objects.requireNonNull(recipe, "recipe");
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(itemCatalog, "itemCatalog");
        if (crafts < 1 || crafts > recipe.maximumCrafts()) {
            return failure(CraftingPlanStatus.INVALID_CRAFT_COUNT, crafts, "Craft count is outside recipe limits");
        }

        for (Optional<ItemInstance> slot : inventory.slots()) {
            if (slot.isPresent()) {
                ItemInstance existing = slot.orElseThrow();
                ItemDefinition existingDefinition = itemCatalog.find(existing.definitionId()).orElse(null);
                if (existingDefinition == null || existing.amount() > existingDefinition.maxStackSize()) {
                    return failure(CraftingPlanStatus.INVALID_INVENTORY, crafts,
                            "Inventory contains an unknown or invalid item stack: " + existing.definitionId());
                }
            }
        }

        for (IngredientRequirement ingredient : recipe.ingredients()) {
            if (itemCatalog.find(ingredient.itemId()).isEmpty()) {
                return failure(CraftingPlanStatus.INVALID_RECIPE, crafts,
                        "Unknown ingredient item: " + ingredient.itemId());
            }
        }
        List<ItemDefinition> outputDefinitions = new ArrayList<>(recipe.outputs().size());
        int totalOutput = 0;
        try {
            for (RecipeOutput output : recipe.outputs()) {
                ItemDefinition definition = itemCatalog.find(output.itemId()).orElse(null);
                if (definition == null) {
                    return failure(CraftingPlanStatus.INVALID_RECIPE, crafts,
                            "Unknown output item: " + output.itemId());
                }
                outputDefinitions.add(definition);
                totalOutput = Math.addExact(totalOutput, Math.multiplyExact(output.amount(), crafts));
            }
        } catch (ArithmeticException failure) {
            return failure(CraftingPlanStatus.INVALID_RECIPE, crafts, "Recipe output quantity overflow");
        }
        if (totalOutput > MAX_OUTPUT_QUANTITY) {
            return failure(CraftingPlanStatus.INVALID_RECIPE, crafts, "Recipe output exceeds quantity limit");
        }

        List<Optional<ItemInstance>> slots = new ArrayList<>(inventory.slots());
        for (IngredientRequirement ingredient : recipe.ingredients()) {
            int required;
            try {
                required = Math.multiplyExact(ingredient.amount(), crafts);
            } catch (ArithmeticException failure) {
                return failure(CraftingPlanStatus.INVALID_RECIPE, crafts, "Ingredient quantity overflow");
            }
            int available = 0;
            for (Optional<ItemInstance> slot : slots) {
                if (slot.isPresent() && slot.orElseThrow().definitionId().equals(ingredient.itemId())) {
                    available = Math.addExact(available, slot.orElseThrow().amount());
                }
            }
            if (available < required) {
                return failure(CraftingPlanStatus.INSUFFICIENT_INGREDIENTS, crafts,
                        "Missing ingredient: " + ingredient.itemId());
            }
            if (ingredient.consumed()) {
                consume(slots, ingredient.itemId(), required);
            }
        }

        for (int index = 0; index < recipe.outputs().size(); index++) {
            RecipeOutput output = recipe.outputs().get(index);
            ItemDefinition definition = outputDefinitions.get(index);
            int remaining = output.amount() * crafts;
            remaining = insert(slots, output.itemId(), remaining, definition.maxStackSize(), inventory.opaqueSlots());
            if (remaining > 0) {
                return failure(CraftingPlanStatus.NO_SPACE, crafts, "Inventory has no room for recipe outputs");
            }
        }

        final long nextRevision;
        try {
            nextRevision = Math.incrementExact(inventory.revision());
        } catch (ArithmeticException failure) {
            return failure(CraftingPlanStatus.CONFLICT, crafts, "Inventory revision is exhausted");
        }
        InventorySnapshot updated = new InventorySnapshot(
                inventory.playerId(), nextRevision, slots, inventory.opaqueSlots());
        return new CraftingPlan(CraftingPlanStatus.SUCCESS, crafts, Optional.of(updated), "Crafting plan ready");
    }

    private void consume(List<Optional<ItemInstance>> slots, NamespacedId itemId, int amount) {
        int remaining = amount;
        for (int index = 0; index < slots.size() && remaining > 0; index++) {
            Optional<ItemInstance> slot = slots.get(index);
            if (slot.isEmpty() || !slot.orElseThrow().definitionId().equals(itemId)) {
                continue;
            }
            ItemInstance existing = slot.orElseThrow();
            int consumed = Math.min(remaining, existing.amount());
            int left = existing.amount() - consumed;
            slots.set(index, left == 0 ? Optional.empty() : Optional.of(new ItemInstance(
                    existing.definitionId(), left, existing.instanceId(), existing.data())));
            remaining -= consumed;
        }
    }

    private int insert(
            List<Optional<ItemInstance>> slots,
            NamespacedId itemId,
            int amount,
            int maximumStackSize,
            java.util.Set<Integer> opaqueSlots) {
        int remaining = amount;
        for (int index = 0; index < slots.size() && remaining > 0; index++) {
            if (opaqueSlots.contains(index)) {
                continue;
            }
            Optional<ItemInstance> slot = slots.get(index);
            if (slot.isEmpty()) {
                continue;
            }
            ItemInstance existing = slot.orElseThrow();
            if (existing.definitionId().equals(itemId)
                    && existing.instanceId().isEmpty()
                    && existing.data().isEmpty()) {
                int space = maximumStackSize - existing.amount();
                if (space > 0) {
                    int inserted = Math.min(space, remaining);
                    slots.set(index, Optional.of(ItemInstance.stack(itemId, existing.amount() + inserted)));
                    remaining -= inserted;
                }
            }
        }
        for (int index = 0; index < slots.size() && remaining > 0; index++) {
            if (!opaqueSlots.contains(index) && slots.get(index).isEmpty()) {
                int inserted = Math.min(maximumStackSize, remaining);
                slots.set(index, Optional.of(ItemInstance.stack(itemId, inserted)));
                remaining -= inserted;
            }
        }
        return remaining;
    }

    private CraftingPlan failure(CraftingPlanStatus status, int crafts, String detail) {
        return new CraftingPlan(status, crafts, Optional.empty(), detail);
    }
}
