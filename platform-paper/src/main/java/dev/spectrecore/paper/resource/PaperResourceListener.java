package dev.spectrecore.paper.resource;

import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.item.ItemInstance;
import dev.spectrecore.api.resource.ResourceActionStatus;
import dev.spectrecore.api.resource.ResourceKind;
import dev.spectrecore.item.ItemRuntimeService;
import dev.spectrecore.paper.item.PaperItemAdapter;
import dev.spectrecore.resource.ResourceRuntimeService;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import org.bukkit.Material;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;

/** Paper event bridge for configured mining, farming, foraging, fishing and hunting resources. */
public final class PaperResourceListener implements Listener {
    private final ResourceRuntimeService resources;
    private final ItemRuntimeService items;
    private final PaperItemAdapter itemAdapter;
    private final Consumer<Throwable> errorHandler;
    private final BooleanSupplier contentReloading;

    public PaperResourceListener(
            ResourceRuntimeService resources,
            ItemRuntimeService items,
            PaperItemAdapter itemAdapter,
            Consumer<Throwable> errorHandler,
            BooleanSupplier contentReloading) {
        this.resources = Objects.requireNonNull(resources, "resources");
        this.items = Objects.requireNonNull(items, "items");
        this.itemAdapter = Objects.requireNonNull(itemAdapter, "itemAdapter");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        this.contentReloading = Objects.requireNonNull(contentReloading, "contentReloading");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (contentReloading.getAsBoolean()) {
            return;
        }
        Material material = event.getBlock().getType();
        ResourceKind kind = blockKind(event);
        NamespacedId target = NamespacedId.parse(material.getKey().toString());
        if (!resources.hasTarget(kind, target)) {
            return;
        }
        if (event.getBlock().getBlockData() instanceof Ageable crop
                && crop.getAge() < crop.getMaximumAge()) {
            event.setCancelled(true);
            return;
        }

        var result = resources.gatherForTarget(
                new PlayerId(event.getPlayer().getUniqueId()),
                kind,
                target,
                heldTool(event.getPlayer()));
        if (result.status() == ResourceActionStatus.UNKNOWN_RESOURCE
                || result.status() == ResourceActionStatus.INVALID_DEFINITION) {
            return;
        }
        if (result.status() != ResourceActionStatus.SUCCESS) {
            event.setCancelled(true);
            if (result.status() == ResourceActionStatus.COOLDOWN) {
                event.getPlayer().sendMessage("Resource recovering: "
                        + result.remainingCooldown().toSeconds() + "s remaining.");
            } else if (result.status() == ResourceActionStatus.INVALID_TOOL) {
                event.getPlayer().sendMessage("You need a suitable tool for this resource.");
            }
            return;
        }
        // Do not suppress vanilla drops until every configured reward has been
        // converted successfully. If a content item becomes invalid at runtime,
        // the player still receives the normal block drops instead of losing loot.
        if (deliver(event.getPlayer(), result.rewards())) {
            event.setDropItems(false);
            event.setExpToDrop(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (contentReloading.getAsBoolean()) {
            return;
        }
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH
                || !(event.getCaught() instanceof Item caught)) {
            return;
        }
        NamespacedId target = NamespacedId.parse(caught.getItemStack().getType().getKey().toString());
        var result = resources.gatherForTarget(
                new PlayerId(event.getPlayer().getUniqueId()),
                ResourceKind.FISHING,
                target,
                heldTool(event.getPlayer()));
        if (result.status() == ResourceActionStatus.UNKNOWN_RESOURCE
                || result.status() == ResourceActionStatus.INVALID_DEFINITION) {
            return;
        }
        if (result.status() == ResourceActionStatus.SUCCESS) {
            if (deliver(event.getPlayer(), result.rewards())) {
                event.setCancelled(true);
                caught.remove();
            }
        } else {
            event.setCancelled(true);
            caught.remove();
        }
        if (result.status() == ResourceActionStatus.COOLDOWN) {
            event.getPlayer().sendMessage("Fishing spot recovering: "
                    + result.remainingCooldown().toSeconds() + "s remaining.");
        } else if (result.status() == ResourceActionStatus.INVALID_TOOL) {
            event.getPlayer().sendMessage("You need a suitable fishing tool.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHunt(EntityDeathEvent event) {
        if (contentReloading.getAsBoolean()) {
            return;
        }
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        NamespacedId target = NamespacedId.parse(event.getEntityType().getKey().toString());
        if (!resources.hasTarget(ResourceKind.HUNTING, target)) {
            return;
        }

        var result = resources.gatherForTarget(
                new PlayerId(killer.getUniqueId()), ResourceKind.HUNTING, target, heldTool(killer));
        if (result.status() == ResourceActionStatus.SUCCESS) {
            // Preserve vanilla loot if a configured reward cannot be materialized.
            // Otherwise the custom table replaces vanilla drops and XP atomically
            // from the player's perspective.
            if (deliver(killer, result.rewards())) {
                event.getDrops().clear();
                event.setDroppedExp(0);
            }
        } else if (result.status() == ResourceActionStatus.COOLDOWN) {
            // Cooldowns must not be bypassed by collecting the entity's vanilla loot.
            event.getDrops().clear();
            event.setDroppedExp(0);
            killer.sendMessage("Hunting resource recovering: "
                    + result.remainingCooldown().toSeconds() + "s remaining.");
        } else if (result.status() == ResourceActionStatus.INVALID_TOOL) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            killer.sendMessage("You need a suitable hunting tool.");
        }
    }

    private Optional<ItemInstance> heldTool(Player player) {
        ItemStack stack = player.getInventory().getItemInMainHand();
        if (stack.getType().isAir()) {
            return Optional.empty();
        }
        try {
            return itemAdapter.fromBukkit(stack);
        } catch (IllegalArgumentException failure) {
            errorHandler.accept(failure);
            return Optional.empty();
        }
    }

    private boolean deliver(Player player, List<ItemInstance> rewards) {
        try {
            // Convert the complete reward batch before mutating the inventory. This
            // avoids partially delivering a batch when one definition is invalid.
            List<ItemStack> stacks = new ArrayList<>(rewards.size());
            for (ItemInstance reward : rewards) {
                var definition = items.find(reward.definitionId()).orElseThrow(
                        () -> new IllegalStateException(
                                "Resource reward references missing item " + reward.definitionId()));
                stacks.add(itemAdapter.toBukkit(reward, definition));
            }
            for (ItemStack stack : stacks) {
                player.getInventory().addItem(stack).values().forEach(overflow ->
                        player.getWorld().dropItemNaturally(player.getLocation(), overflow));
            }
            return true;
        } catch (RuntimeException failure) {
            errorHandler.accept(failure);
            return false;
        }
    }

    private ResourceKind blockKind(BlockBreakEvent event) {
        if (event.getBlock().getBlockData() instanceof Ageable) {
            return ResourceKind.FARMING;
        }
        String name = event.getBlock().getType().name();
        if (name.endsWith("_LOG") || name.endsWith("_WOOD") || name.endsWith("_LEAVES")
                || name.endsWith("_STEM") || name.endsWith("_HYPHAE")) {
            return ResourceKind.FORAGING;
        }
        return ResourceKind.MINING;
    }
}
