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
        if (killer == null) {
            return;
        }
        var party = parties.partyOf(new PlayerId(killer.getUniqueId()));
        if (party.isEmpty()) {
            return;
        }
        var activeRun = dungeons.activeRunForParty(party.orElseThrow().id());
        if (activeRun.isEmpty()) {
            return;
        }
        NamespacedId target = NamespacedId.parse(event.getEntityType().getKey().toString());
        dungeons.recordProgress(
                activeRun.orElseThrow().id(),
                MOB_KILLED,
                target,
                1,
                TransactionId.create());
    }
}
