package dev.spectrecore.paper.production;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.production.CraftingPlan;
import dev.spectrecore.api.production.CraftingPlanStatus;
import dev.spectrecore.api.production.InventorySnapshot;
import dev.spectrecore.item.ItemRuntimeService;
import dev.spectrecore.paper.item.PaperItemAdapter;
import dev.spectrecore.production.ProductionRuntimeService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Main-thread inventory bridge that preserves ordinary non-SpectreCore items. */
public final class PaperCraftingAdapter {
    private final ProductionRuntimeService production;
    private final ItemRuntimeService items;
    private final PaperItemAdapter itemAdapter;

    public PaperCraftingAdapter(
            ProductionRuntimeService production, ItemRuntimeService items, PaperItemAdapter itemAdapter) {
        this.production = java.util.Objects.requireNonNull(production, "production");
        this.items = java.util.Objects.requireNonNull(items, "items");
        this.itemAdapter = java.util.Objects.requireNonNull(itemAdapter, "itemAdapter");
    }

    public CraftingPlan craft(Player player, NamespacedId recipeId, int crafts) {
        java.util.Objects.requireNonNull(player, "player");
        if (!Bukkit.isPrimaryThread()) {
            return failure(crafts, "Crafting inventory operations must run on the server thread.");
        }
        ItemStack[] original = cloneContents(player.getInventory().getStorageContents());
        List<Optional<ItemInstance>> slots = new ArrayList<>(original.length);
        Set<Integer> opaqueSlots = new HashSet<>();
        try {
            for (int index = 0; index < original.length; index++) {
                ItemStack stack = original[index];
                if (stack == null || stack.getType().isAir()) {
                    slots.add(Optional.empty());
                    continue;
                }
                Optional<ItemInstance> instance = itemAdapter.fromBukkit(stack);
                if (instance.isEmpty()
                        || items.find(instance.orElseThrow().definitionId()).isEmpty()) {
                    slots.add(Optional.empty());
                    opaqueSlots.add(index);
                } else {
                    slots.add(instance);
                }
            }
        } catch (IllegalArgumentException failure) {
            return failure(crafts, "Inventory contains invalid SpectreCore item data: " + failure.getMessage());
        }

        InventorySnapshot snapshot = new InventorySnapshot(
                new PlayerId(player.getUniqueId()), 0, slots, opaqueSlots);
        CraftingPlan plan = production.plan(recipeId, snapshot, crafts);
        if (plan.status() != CraftingPlanStatus.SUCCESS) {
            return plan;
        }

        ItemStack[] replacement = new ItemStack[original.length];
        List<Optional<ItemInstance>> updatedSlots = plan.updatedInventory().orElseThrow().slots();
        try {
            for (int index = 0; index < replacement.length; index++) {
                if (opaqueSlots.contains(index)) {
                    replacement[index] = cloneStack(original[index]);
                } else if (updatedSlots.get(index).isPresent()) {
                    ItemInstance instance = updatedSlots.get(index).orElseThrow();
                    var definition = items.find(instance.definitionId()).orElseThrow(
                            () -> new IllegalStateException("Craft output definition disappeared: "
                                    + instance.definitionId()));
                    replacement[index] = itemAdapter.toBukkit(instance, definition);
                }
            }
        } catch (RuntimeException failure) {
            return failure(crafts, "Could not prepare crafting output: " + failure.getMessage());
        }

        if (!sameContents(original, player.getInventory().getStorageContents())) {
            return failure(crafts, "Inventory changed while the crafting plan was being prepared.");
        }
        try {
            player.getInventory().setStorageContents(replacement);
        } catch (IllegalArgumentException failure) {
            return failure(crafts, "Paper rejected the crafting inventory update: " + failure.getMessage());
        }
        return plan;
    }

    private static ItemStack[] cloneContents(ItemStack[] contents) {
        ItemStack[] copy = new ItemStack[contents.length];
        for (int index = 0; index < contents.length; index++) {
            copy[index] = cloneStack(contents[index]);
        }
        return copy;
    }

    private static ItemStack cloneStack(ItemStack stack) {
        return stack == null ? null : stack.clone();
    }

    private static boolean sameContents(ItemStack[] first, ItemStack[] second) {
        if (first.length != second.length) {
            return false;
        }
        for (int index = 0; index < first.length; index++) {
            ItemStack left = first[index];
            ItemStack right = second[index];
            if (left == null || right == null) {
                if (left != right) {
                    return false;
                }
            } else if (left.getAmount() != right.getAmount() || !left.isSimilar(right)) {
                return false;
            }
        }
        return true;
    }

    private static CraftingPlan failure(int crafts, String detail) {
        return new CraftingPlan(CraftingPlanStatus.INVALID_INVENTORY,
                crafts, Optional.empty(), detail);
    }
}
