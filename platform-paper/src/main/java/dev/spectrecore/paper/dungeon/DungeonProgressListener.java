package dev.spectrecore.paper.dungeon;

import dev.spectrecore.api.dungeon.DungeonService;
import dev.spectrecore.dungeon.DungeonRuntimeService;
import dev.spectrecore.api.id.NamespacedId;
import dev.spectrecore.api.id.PlayerId;
import dev.spectrecore.api.id.TransactionId;
import dev.spectrecore.api.social.PartyService;
import java.util.Objects;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import dev.spectrecore.dungeon.DefaultDungeonService;
import dev.spectrecore.dungeon.PersistedDungeonRun;
import org.bukkit.Location;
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
    private final DungeonRuntimeService definitions;
    private final DefaultDungeonService persistentRuns;
    private final BooleanSupplier recoveryComplete;
    private final Consumer<List<PersistedDungeonRun>> onStateChanged;

    public DungeonProgressListener(
            PartyService parties, DungeonService dungeons, DungeonRuntimeService definitions,
            BooleanSupplier recoveryComplete, Consumer<List<PersistedDungeonRun>> onStateChanged) {
        this.parties = Objects.requireNonNull(parties, "parties");
        this.dungeons = Objects.requireNonNull(dungeons, "dungeons");
        this.definitions = Objects.requireNonNull(definitions, "definitions");
        if (!(dungeons instanceof DefaultDungeonService service)) {
            throw new IllegalArgumentException("Dungeon progress persistence requires DefaultDungeonService");
        }
        this.persistentRuns = service;
        this.recoveryComplete = Objects.requireNonNull(recoveryComplete, "recoveryComplete");
        this.onStateChanged = Objects.requireNonNull(onStateChanged, "onStateChanged");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer != null) {
            record(killer, event.getEntity().getLocation(), MOB_KILLED,
                    NamespacedId.parse(event.getEntityType().getKey().toString()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        record(event.getPlayer(), event.getClickedBlock().getLocation(),
                NamespacedId.parse("spectre:event.interacted"),
                NamespacedId.parse(event.getClickedBlock().getType().getKey().toString()));
    }

    private void record(Player player, Location eventLocation, NamespacedId eventType, NamespacedId target) {
        if (!recoveryComplete.getAsBoolean()) {
            return;
        }
        var party = parties.partyOf(new PlayerId(player.getUniqueId()));
        if (party.isEmpty()) {
            return;
        }
        var activeRun = dungeons.activeRunForParty(party.orElseThrow().id());
        if (activeRun.isEmpty()) {
            return;
        }
        var definition = definitions.find(activeRun.orElseThrow().dungeonId()).orElse(null);
        if (definition == null
                || !WorldGuardDungeonRegionAdapter.contains(eventLocation, definition.region())) {
            return;
        }
        List<PersistedDungeonRun> before = persistentRuns.persistedActiveRuns();
        var result = dungeons.recordProgress(
                activeRun.orElseThrow().id(), eventType, target, 1, TransactionId.create());
        if (result.status() == dev.spectrecore.api.dungeon.DungeonOperationStatus.SUCCESS) {
            onStateChanged.accept(before);
        }
    }
}
