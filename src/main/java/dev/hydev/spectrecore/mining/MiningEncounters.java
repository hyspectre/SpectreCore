package dev.hydev.spectrecore.mining;

import static dev.hydev.spectrecore.relicario.RelicarioModule.miningBonus;

import dev.hydev.spectrecore.config.ModuleConfiguration;
import dev.hydev.spectrecore.config.Settings;
import dev.hydev.spectrecore.integration.WorldGuardBridge;
import dev.hydev.spectrecore.migration.MmoBridge;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Player-triggered, natural-ore encounters. MythicMobs defines the creatures;
 * SpectreCore alone owns chance, provenance, cooldowns and rewards.
 */
public final class MiningEncounters implements Listener {
    private final JavaPlugin plugin;
    private final MiningLuck luck;
    private final MythicMiningSpawns mythic;
    private final MiningProgression progression;
    private final WorldGuardBridge regions;
    private final MmoBridge mmo = new MmoBridge();
    private final NamespacedKey kindKey, ownerKey;
    private final Map<String, Map<UUID, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, String> active = new HashMap<>();
    private final Set<String> pending = new HashSet<>();
    private final Set<String> warned = new HashSet<>();
    private boolean enabled;
    private BukkitTask pursuit;

    public MiningEncounters(JavaPlugin plugin, MiningLuck luck) {
        this.plugin = plugin; this.luck = luck;
        mythic = new MythicMiningSpawns(plugin);
        progression = new MiningProgression(plugin);
        regions = new WorldGuardBridge(plugin.getLogger());
        kindKey = new NamespacedKey(plugin, "mining_encounter_kind");
        ownerKey = new NamespacedKey(plugin, "mining_encounter_owner");
    }
    private YamlConfiguration config() {
        return ModuleConfiguration.module(plugin, "tesoros/mineria.yml");
    }
    public void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        enabled=true;
        // At most 12 mobs, one follow-up every 40 ticks: never per-tick
        // pathfinding or scans of other world entities.
        pursuit=Bukkit.getScheduler().runTaskTimer(plugin,this::retarget,40L,40L);
    }
    private void retarget() {
        active.keySet().removeIf(id -> {
            Entity entity=Bukkit.getEntity(id);
            if(!(entity instanceof Mob mob) || mob.isDead() || !mob.isValid()) return true;
            String raw=mob.getPersistentDataContainer().get(ownerKey,PersistentDataType.STRING);
            if(raw==null)return true;
            try {
                Player owner=Bukkit.getPlayer(UUID.fromString(raw));
                if(owner==null || !owner.isOnline() || owner.getGameMode()!=GameMode.SURVIVAL
                        || owner.getWorld()!=mob.getWorld())return false;
                if(owner.getLocation().distanceSquared(mob.getLocation())>24*24)return false;
                if(mob.getTarget()!=owner)mob.setTarget(owner);
            } catch(IllegalArgumentException invalid) {
                return true;
            }
            return false;
        });
    }
    public void disable() {
        if(pursuit!=null){pursuit.cancel();pursuit=null;}
        if(enabled)HandlerList.unregisterAll(this);
        enabled=false;
        for(UUID id : Set.copyOf(active.keySet())) {
            Entity mob = Bukkit.getEntity(id);
            if(mob != null)mob.remove();
        }
        active.clear();
        pending.clear();
        cooldowns.clear();
    }
    private boolean trigger(String kind, Material ore) {
        return config().getStringList("encuentros."+kind+".menas").contains(ore.name());
    }
    private boolean canEncounter(Player player,String kind) {
        return switch(kind) {
            case "duende" -> progression.meets(player,"duendes");
            case "prospector" -> progression.meets(player,"resonancia");
            case "prospector-mitrilo" -> progression.meets(player,"mitrilo") && progression.mithrilContract(player);
            default -> false;
        };
    }
    public void naturalOreBroken(Player player, Block block) {
        if (!enabled || player.getGameMode()!=GameMode.SURVIVAL || !player.isOnline()
                || player.getWorld().getDifficulty()==Difficulty.PEACEFUL)return;
        String kind = trigger("duende",block.getType())?"duende":
                trigger("prospector",block.getType())?"prospector":
                trigger("prospector-mitrilo",block.getType())?"prospector-mitrilo":null;
        if(kind==null || !canEncounter(player,kind)) return;
        String key="encuentros."+kind+".";
        YamlConfiguration cfg=config();
        int cap=cfg.getInt("encuentros.max-activos",12);
        // Vanished/unloaded mobs cannot permanently consume the server cap.
        // This is bounded by max-activos (12 by default), never a global scan.
        active.keySet().removeIf(id->{
            Entity mob=Bukkit.getEntity(id);
            return mob==null || mob.isDead() || !mob.isValid();
        });
        if(active.size()+pending.size()>=cap)return;
        long now=System.currentTimeMillis();
        Map<UUID,Long> timer=cooldowns.computeIfAbsent(kind,unused->new HashMap<>());
        long wait=Math.max(0,cfg.getLong(key+"recarga-segundos",90))*1000L;
        if(now-timer.getOrDefault(player.getUniqueId(),0L)<wait)return;
        String reserve=kind+":"+player.getUniqueId();
        if(!pending.add(reserve))return;
        double chance=MiningLuckRules.chance(
                cfg.getDouble(key+"probabilidad",0),
                luck.stat(player),
                cfg.getDouble("suerte.encuentros.incremento-relativo-por-punto",1.5),
                cfg.getDouble("suerte.encuentros.multiplicador-maximo",2.0));
        // The existing Prospectors relic applies to encounters of both kinds.
        String spawnBonus=kind.equals("prospector-mitrilo")?"prospector_chance":kind+"_chance";
        chance = Math.min(100, chance * (1 + miningBonus(plugin, player, spawnBonus) / 100));
        if(ThreadLocalRandom.current().nextDouble(100)>=chance) {
            pending.remove(reserve);
            return;
        }
        // BlockBreakEvent MONITOR still sees the ore; spawn only after removal.
        Location original=block.getLocation();
        UUID owner=player.getUniqueId();
        Bukkit.getScheduler().runTask(plugin,()->{
            try {
                if(!enabled || !plugin.isEnabled() || !player.isOnline() ||
                        !player.getUniqueId().equals(owner) || player.getWorld()!=original.getWorld() ||
                        player.getLocation().distanceSquared(original)>400) return;
                if(player.getGameMode()!=GameMode.SURVIVAL || !canEncounter(player,kind)
                        || player.getWorld().getDifficulty()==Difficulty.PEACEFUL || active.size()>=cap)return;
                Location spawn=findLocation(player,original);
                if(spawn==null)return;
                String mobId=cfg.getString(key+"mob","");
                Entity spawned=mythic.spawn(mobId,spawn);
                if(!(spawned instanceof LivingEntity living)) {
                    if(spawned!=null)spawned.remove();
                    return;
                }
                spawned.getPersistentDataContainer().set(kindKey,PersistentDataType.STRING,kind);
                spawned.getPersistentDataContainer().set(ownerKey,PersistentDataType.STRING,owner.toString());
                active.put(spawned.getUniqueId(),kind);
                if(spawned instanceof Mob mob) {
                    mob.setAI(true);
                    mob.setTarget(player);
                }
                timer.put(owner,System.currentTimeMillis());
                player.sendMessage(switch(kind) {
                    case "duende" -> Settings.message("tesoros","MiningEncounters.duende",
                            "<gold>✦ ¡Un Duende del Oro salió de las rocas!");
                    case "prospector-mitrilo" -> Settings.message("tesoros","MiningEncounters.prospector-mitrilo",
                            "<aqua>✦ ¡Un Prospector de Mitrilo emerge de las rocas!");
                    default -> Settings.message("tesoros","MiningEncounters.prospector",
                            "<light_purple>✦ ¡Has despertado a un Prospector Antiguo!");
                });
                player.playSound(player.getLocation(),
                        Settings.sound("tesoros","MiningEncounters.sonido-encuentro",Sound.BLOCK_AMETHYST_BLOCK_CHIME),
                        Settings.f("tesoros","MiningEncounters.volumen",0.7f),
                        switch(kind) {
                            case "duende" -> Settings.f("tesoros","MiningEncounters.tono-duende",1.7f);
                            case "prospector-mitrilo" -> Settings.f("tesoros","MiningEncounters.tono-prospector-mitrilo",1.1f);
                            default -> Settings.f("tesoros","MiningEncounters.tono-prospector",0.7f);
                        });
            } finally { pending.remove(reserve); }
        });
    }

    private Location findLocation(Player owner, Location ore) {
        if(ore.getWorld()==null
                || !ore.getWorld().isChunkLoaded(ore.getBlockX()>>4,ore.getBlockZ()>>4)
                || !regions.canBuild(owner,ore))return null;
        Location center=owner.getLocation();
        // Test a few positions at actual player-foot height, not the ore's
        // often fully enclosed height. Never load chunks for a spawn.
        int[][] offsets={{2,0},{-2,0},{0,2},{0,-2},{2,2},{-2,-2},{-2,2},{2,-2},{0,0}};
        for(int delta=0;delta<=2;delta++){
            for(int yShift:delta==0?new int[]{0}:new int[]{delta,-delta}){
                for(int[] offset:offsets) {
                    Location attempt=center.clone().add(offset[0],yShift,offset[1]);
                    if(!attempt.getWorld().isChunkLoaded(attempt.getBlockX()>>4,attempt.getBlockZ()>>4))
                        continue;
                    Block feet=attempt.getBlock();
                    Block head=feet.getRelative(0,1,0);
                    Block floor=feet.getRelative(0,-1,0);
                    if(!feet.getType().isAir() || !head.getType().isAir()
                            || !floor.getType().isSolid()) continue;
                    if(!regions.canBuild(owner,attempt))continue;
                    return attempt.getBlock().getLocation().add(.5,0,.5);
                }
            }
        }
        return null;
    }

    private void reward(Player player,String kind,String suffix,double stat) {
        String root="encuentros."+kind+".botin."+suffix+".";
        var cfg=config();
        double chance=MiningLuckRules.chance(
                cfg.getDouble(root+"probabilidad",0),stat,
                cfg.getDouble("suerte.botin.incremento-relativo-por-punto",1),
                cfg.getDouble("suerte.botin.multiplicador-maximo",1.8));
        // Keep existing rewards unchanged. The new encounter's Cénit is boosted only by Luck.
        if(!kind.equals("prospector-mitrilo"))
            chance = Math.min(100, chance * (1 + miningBonus(plugin, player, kind + "_chance") / 100));
        if(ThreadLocalRandom.current().nextDouble(100)>=chance)return;
        int min=cfg.getInt(root+"minimo",1),max=cfg.getInt(root+"maximo",1);
        if(min<1||max<min||max>32)return;
        int amount=ThreadLocalRandom.current().nextInt(min,max+1);
        if(suffix.equals("paladio"))
            amount=MiningLuckRules.quantity(amount,32,stat,
                    cfg.getDouble("suerte.cantidad-paladio.por-punto",1),
                    cfg.getDouble("suerte.cantidad-paladio.maximo-porcentaje",35),
                    ThreadLocalRandom.current().nextDouble(100));
        String id=cfg.getString(root+"id","");
        String type=cfg.getString(root+"tipo","MATERIAL");
        boolean cenit=kind.equals("prospector-mitrilo") && suffix.equals("cenit");
        if(!id.matches("[A-Z0-9_]{2,64}") || !(cenit
                ? type.equals("CONSUMABLE") && id.equals("MEJORA_ARMA1") : type.equals("MATERIAL")))return;
        ItemStack item=mmo.build(type,id,amount);
        if(item==null) {
            if(warned.add(type+":"+id))
                plugin.getLogger().warning("Encuentros mineros: falta recompensa "+type+":"+id);
            return;
        }
        for(ItemStack remaining:player.getInventory().addItem(item).values()) {
            player.getWorld().dropItem(player.getLocation(),remaining,drop->{
                drop.setOwner(player.getUniqueId());
                drop.setThrower(player.getUniqueId());
                drop.setPickupDelay(10);
            });
        }
        if(cenit) {
            player.sendMessage(Settings.message("tesoros","MiningEncounters.cenit",
                    "<gold>✦ Botín excepcional: <white>{cantidad} {nombre}",
                    "cantidad",amount,"nombre",cfg.getString(root+"nombre","Cénit")));
            player.playSound(player.getLocation(),
                    Settings.sound("tesoros","MiningEncounters.sound-cenit",Sound.ENTITY_PLAYER_LEVELUP),
                    Settings.f("tesoros","MiningEncounters.volumen-cenit",0.7f),
                    Settings.f("tesoros","MiningEncounters.tono-cenit",1.3f));
            Particle sparkle=Settings.particle("tesoros","MiningEncounters.particle-cenit",Particle.END_ROD);
            if(sparkle.getDataType()==Void.class)
                player.spawnParticle(sparkle,player.getLocation().add(0,1,0),
                        Math.clamp(Settings.i("tesoros","MiningEncounters.particulas-cenit",20),0,64),
                        0.45,0.6,0.45,0.02);
            return;
        }
        player.sendMessage(Settings.message("tesoros","MiningEncounters.recompensa",
                "<green>✦ Hallazgo minero: <white>{cantidad} {nombre}",
                "cantidad",amount,"nombre",cfg.getString(root+"nombre","Material raro")));
    }

    @EventHandler public void death(EntityDeathEvent event) {
        Entity entity=event.getEntity();
        String kind=entity.getPersistentDataContainer().get(kindKey,PersistentDataType.STRING);
        if(kind==null || !List.of("duende","prospector","prospector-mitrilo").contains(kind))return;
        active.remove(entity.getUniqueId());
        // No vanilla drops alongside the native rewards.
        event.getDrops().clear();
        event.setDroppedExp(0);
        String ownerId=entity.getPersistentDataContainer().get(ownerKey,PersistentDataType.STRING);
        if(ownerId==null || event.getEntity().getKiller()==null)return;
        final UUID id;
        try{id=UUID.fromString(ownerId);}catch(IllegalArgumentException invalid){return;}
        Player owner=Bukkit.getPlayer(id);
        if(owner==null || !owner.isOnline() || owner.getGameMode()!=GameMode.SURVIVAL
                || owner.getWorld()!=entity.getWorld()
                || owner.getLocation().distanceSquared(entity.getLocation())>48*48)return;
        if(kind.equals("prospector-mitrilo") && !canEncounter(owner,kind))return;
        double stat=luck.stat(owner);
        if(kind.equals("duende"))reward(owner,kind,"chatarra",stat);
        else if(kind.equals("prospector-mitrilo")) {
            reward(owner,kind,"mitrilo",stat);
            reward(owner,kind,"cenit",stat);
        } else {
            reward(owner,kind,"chatarra",stat);
            reward(owner,kind,"paladio",stat);
            reward(owner,kind,"fragmento",stat);
        }
    }
}
