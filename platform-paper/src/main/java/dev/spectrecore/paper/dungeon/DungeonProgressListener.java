package dev.spectrecore.paper.dungeon;

import dev.spectrecore.api.dungeon.DungeonService;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartyService;
import java.util.Objects;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;

/** Bridges confirmed player mob kills into active party dungeon objectives. */
public final class DungeonProgressListener implements Listener {
    private static final NamespacedId MOB_KILLED =
            NamespacedId.parse("spectre:event.mob_killed");

    private final PartyService parties;
    private final DungeonService dungeons;

    public DungeonProgressListener(PartyService parties, DungeonService dungeons) {
        this.parties = Objects.requireNonNull(parties, "parties");
        this.dungeons = Objects.requireNonNull(dungeons, "dungeons");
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
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        record(event.getPlayer(),
                NamespacedId.parse("spectre:event.interacted"),
                NamespacedId.parse(event.getClickedBlock().getType().getKey().toString()));
    }

    private void record(Player player, NamespacedId eventType, NamespacedId target) {
        var party = parties.partyOf(new PlayerId(player.getUniqueId()));
        if (party.isEmpty()) {
            return;
        }
        var activeRun = dungeons.activeRunForParty(party.orElseThrow().id());
        if (activeRun.isEmpty()) {
            return;
        }
        dungeons.recordProgress(
                activeRun.orElseThrow().id(), eventType, target, 1, TransactionId.create());
    }
}
