package dev.hydev.spectrecore.mining;

import dev.hydev.spectrecore.config.Settings;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.function.BiConsumer;

/** Private, transient projections of player-owned persisted geode anchors. */
final class GeodeModels implements Listener {
    private record Id(UUID owner, NamespacedKey key) { }
    private record Model(List<BlockDisplay> parts, Interaction hitbox, Block block) { }
    private final JavaPlugin plugin;
    private final MithrilRegionAccess regions;
    private final BiConsumer<Player,Block> open;
    private final Map<Id,Model> models=new HashMap<>();
    private final Map<UUID,Id> hitboxes=new HashMap<>();
    private final Map<Id,Long> lastClick=new HashMap<>();
    GeodeModels(JavaPlugin plugin,MithrilRegionAccess regions,BiConsumer<Player,Block> open) {
        this.plugin=plugin;this.regions=regions;this.open=open;
    }
    private int setting(String key) { return Settings.module("tesoros/mineria.yml").getInt("geodas."+key); }
    /** Only loaded air, visible from the current player's eye; no terrain replacement. */
    Block findAir(Player p, Block ore, java.util.function.Predicate<Block> occupied) {
        if(models.size()>=setting("max-modelos-activos"))return null;
        Location eye=p.getEyeLocation(), feet=p.getLocation();
        World world=p.getWorld();
        int radius=setting("radio-busqueda");
        List<Block> candidates=new ArrayList<>();
        for(int x=-radius;x<=radius;x++)for(int y=-radius;y<=radius;y++)for(int z=-radius;z<=radius;z++) {
            int bx=feet.getBlockX()+x,by=feet.getBlockY()+y,bz=feet.getBlockZ()+z;
            if(by<world.getMinHeight()||by>=world.getMaxHeight()||!world.isChunkLoaded(bx>>4,bz>>4))continue;
            Block b=world.getBlockAt(bx,by,bz);
            if(!b.getType().isAir()||occupied.test(b))continue;
            Location center=b.getLocation().add(.5,.5,.5);
            if(center.distanceSquared(feet)<2.25||center.distanceSquared(eye)>radius*radius)continue;
            candidates.add(b);
        }
        candidates.sort(Comparator.comparingDouble(b->b.getLocation().add(.5,.5,.5).distanceSquared(eye)
                + .15*b.getLocation().distanceSquared(ore.getLocation())));
        for(Block b:candidates) {
            Location center=b.getLocation().add(.5,.5,.5);
            var direction=center.toVector().subtract(eye.toVector());
            if(world.rayTraceBlocks(eye,direction,direction.length(),FluidCollisionMode.NEVER,true)!=null)continue;
            if(regions.canBuild(p,b))return b;
        }
        return null;
    }
    boolean show(Player player,NamespacedKey key,Block block) {
        Id id=new Id(player.getUniqueId(),key);
        Model previous=models.get(id);
        if(previous!=null) {
            if(previous.hitbox.isValid()&&previous.parts.stream().allMatch(Entity::isValid)
                    && block.getType().isAir())return true;
            remove(id);
        }
        if(models.size()>=setting("max-modelos-activos")
                ||!block.getWorld().isChunkLoaded(block.getX()>>4,block.getZ()>>4)
                ||!block.getType().isAir()||!regions.canBuild(player,block))return false;
        List<BlockDisplay> parts=new ArrayList<>();
        Interaction hitbox=null;
        try {
            Location center=block.getLocation().add(.5,0,.5);
            for(var part:Settings.module("tesoros/mineria.yml").getMapList("geodas.modelo")) {
                Material material=Material.valueOf((String)part.get("material"));
                List<?> pos=(List<?>)part.get("posicion"), scale=(List<?>)part.get("escala");
                List<?> rotation=(List<?>)part.get("rotacion");
                BlockDisplay display=center.getWorld().spawn(center,BlockDisplay.class,e->{
                    e.setBlock(material.createBlockData());
                    e.setPersistent(false);e.setInvulnerable(true);e.setGravity(false);e.setVisibleByDefault(false);
                    e.setBrightness(new Display.Brightness(15,15));
                    var q=new Quaternionf().rotationXYZ((float)java.lang.Math.toRadians(num(rotation,0)),
                            (float)java.lang.Math.toRadians(num(rotation,1)),(float)java.lang.Math.toRadians(num(rotation,2)));
                    Vector3f size=new Vector3f(num(scale,0),num(scale,1),num(scale,2));
                    Vector3f translation=new Vector3f(num(pos,0),num(pos,1),num(pos,2));
                    translation.sub(q.transform(new Vector3f(size).mul(.5f)));
                    e.setTransformation(new Transformation(translation,q,size,new Quaternionf()));
                });
                parts.add(display);player.showEntity(plugin,display);
            }
            hitbox=center.getWorld().spawn(center,Interaction.class,e->{
                e.setInteractionWidth(.98f);e.setInteractionHeight(1f);e.setResponsive(true);
                e.setPersistent(false);e.setInvulnerable(true);e.setVisibleByDefault(false);
            });
            player.showEntity(plugin,hitbox);
            models.put(id,new Model(parts,hitbox,block));hitboxes.put(hitbox.getUniqueId(),id);
            return true;
        } catch(RuntimeException failure) {
            parts.forEach(Entity::remove);if(hitbox!=null)hitbox.remove();
            plugin.getLogger().log(java.util.logging.Level.WARNING,"No se pudo mostrar la geoda",failure);return false;
        }
    }
    private static float num(List<?> values,int i) {return ((Number)values.get(i)).floatValue();}
    @EventHandler(ignoreCancelled=true)
    public void clickAt(org.bukkit.event.player.PlayerInteractAtEntityEvent e) {click(e);}
    @EventHandler(ignoreCancelled=true)
    public void click(PlayerInteractEntityEvent e) {
        Id id=hitboxes.get(e.getRightClicked().getUniqueId());if(id==null)return;
        e.setCancelled(true);
        if(e.getHand()!=EquipmentSlot.HAND||!id.owner.equals(e.getPlayer().getUniqueId()))return;
        // Some clients send both INTERACT_AT and INTERACT for the same click.
        long now=System.nanoTime();
        Long previous=lastClick.get(id);
        if(previous!=null&&now-previous<100_000_000L)return;
        lastClick.put(id,now);
        Model model=models.get(id);
        if(model!=null&&model.block.getWorld()==e.getPlayer().getWorld()
                &&model.block.getLocation().add(.5,.5,.5).distanceSquared(e.getPlayer().getEyeLocation())<=25)
            open.accept(e.getPlayer(),model.block);
    }
    @EventHandler(ignoreCancelled=true)
    public void damage(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if(hitboxes.containsKey(e.getEntity().getUniqueId()))e.setCancelled(true);
    }
    void retain(Player p,Set<NamespacedKey> keys) {
        for(Id id:List.copyOf(models.keySet()))if(id.owner.equals(p.getUniqueId())&&!keys.contains(id.key))remove(id);
    }
    void remove(Player p,NamespacedKey key) {remove(new Id(p.getUniqueId(),key));}
    private void remove(Id id) {
        lastClick.remove(id);
        Model model=models.remove(id);if(model==null)return;
        hitboxes.remove(model.hitbox.getUniqueId());model.hitbox.remove();model.parts.forEach(Entity::remove);
    }
    void clear() {for(Id id:List.copyOf(models.keySet()))remove(id);}
}
