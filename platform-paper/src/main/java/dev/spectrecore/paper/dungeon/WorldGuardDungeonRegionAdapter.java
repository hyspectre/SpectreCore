package dev.spectrecore.paper.dungeon;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dev.spectrecore.api.dungeon.DungeonRegionDefinition;
import java.util.Objects;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Paper-side access to WorldGuard regions used as dungeon boundaries. */
public final class WorldGuardDungeonRegionAdapter {
    private WorldGuardDungeonRegionAdapter() {
    }

    public static boolean contains(Player player, DungeonRegionDefinition definition) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(definition, "definition");
        return contains(player.getLocation(), definition);
    }

    public static boolean contains(Location location, DungeonRegionDefinition definition) {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(definition, "definition");
        World world = location.getWorld();
        if (world == null || !world.getName().equals(definition.worldName())) {
            return false;
        }
        ProtectedRegion region = findRegion(world, definition.regionId());
        return region != null && region.contains(BlockVector3.at(
                location.getBlockX(), location.getBlockY(), location.getBlockZ()));
    }

    public static boolean exists(DungeonRegionDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        World world = org.bukkit.Bukkit.getWorld(definition.worldName());
        return world != null && findRegion(world, definition.regionId()) != null;
    }

    private static ProtectedRegion findRegion(World world, String regionId) {
        RegionManager manager = WorldGuard.getInstance().getPlatform()
                .getRegionContainer().get(BukkitAdapter.adapt(world));
        return manager == null ? null : manager.getRegion(regionId);
    }
}
