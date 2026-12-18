package dev.spectrecore.paper.player;

import dev.spectrecore.api.id.PlayerId;
import java.util.Objects;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerProfileListener implements Listener {
    private final PlayerProfileManager profiles;

    public PlayerProfileListener(PlayerProfileManager profiles) {
        this.profiles = Objects.requireNonNull(profiles, "profiles");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        profiles.onJoin(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        profiles.onQuit(new PlayerId(event.getPlayer().getUniqueId()));
    }
}
