package dev.spectrecore.paper.adventure;

import dev.spectrecore.adventure.AdventureRuntimeService;
import dev.spectrecore.api.adventure.QuestDefinition;
import dev.spectrecore.api.adventure.QuestService;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import java.util.Objects;
import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/** Routes supported Paper world events into persistent quest objective progress. */
public final class QuestProgressListener implements Listener {
    private static final NamespacedId MOB_KILLED =
            NamespacedId.parse("spectre:event.mob_killed");
    private static final NamespacedId INTERACTED =
            NamespacedId.parse("spectre:event.interacted");

    private final AdventureRuntimeService catalog;
    private final QuestService quests;
    private final Consumer<Throwable> errorHandler;

    public QuestProgressListener(
            AdventureRuntimeService catalog, QuestService quests, Consumer<Throwable> errorHandler) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.quests = Objects.requireNonNull(quests, "quests");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer != null) {
            record(killer, MOB_KILLED,
                    NamespacedId.parse(event.getEntityType().getKey().toString()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            record(event.getPlayer(), INTERACTED,
                    NamespacedId.parse(event.getClickedBlock().getType().getKey().toString()));
        }
    }

    private void record(Player player, NamespacedId eventType, NamespacedId targetId) {
        PlayerId playerId = new PlayerId(player.getUniqueId());
        for (QuestDefinition quest : catalog.snapshot().quests().values()) {
            boolean matches = quest.objectives().stream().anyMatch(objective ->
                    objective.eventType().equals(eventType) && objective.targetId().equals(targetId));
            if (!matches) {
                continue;
            }
            quests.recordProgress(
                    playerId, quest, eventType, targetId, 1, TransactionId.create())
                    .whenComplete((result, failure) -> {
                        if (failure != null) {
                            errorHandler.accept(failure);
                        }
                    });
        }
    }
}
