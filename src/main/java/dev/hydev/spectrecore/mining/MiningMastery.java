package dev.hydev.spectrecore.mining;

import dev.hydev.spectrecore.SpectreCorePlugin;
import dev.hydev.spectrecore.config.Settings;
import dev.hydev.spectrecore.migration.MmoBridge;
import dev.hydev.spectrecore.storage.ClaimJournal;
import dev.hydev.spectrecore.systems.EconomyBridge;
import dev.hydev.spectrecore.text.TextService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

/** Five independent persistent proficiencies. AuraSkills remains the level authority. */
final class MiningMastery implements Listener {
    enum Branch {
        PALADIO("paladio", "paladio"), PERDIDO("pico-perdido", "resonancia"),
        GEMAS("gemas-mitrilo", "mitrilo"), MITRILO("mitrilo", "mitrilo"), GEODAS("geodas", "arcana");
        final String id, milestone;
        Branch(String id, String milestone) { this.id=id; this.milestone=milestone; }
    }
    private record Quote(int rank, int bonus, int nextBonus, long coins, String material, int amount) { }
    private static final class Holder implements InventoryHolder {
        final Map<Integer, Branch> slots = new HashMap<>();
        final Map<Branch, Quote> quotes = new EnumMap<>(Branch.class);
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }
    private final JavaPlugin plugin;
    private final MiningProgression progression;
    private final MiningModule mining;
    private final EconomyBridge economy = new EconomyBridge();
    private final MmoBridge mmo;
    MiningMastery(JavaPlugin plugin, MiningProgression progression, MiningModule mining, MmoBridge mmo) {
        this.plugin=plugin; this.progression=progression; this.mining=mining; this.mmo=mmo;
    }
    private YamlConfiguration config() { return Settings.module("tesoros/mineria.yml"); }
    private String path(Branch branch) { return "maestria.ramas." + branch.id + "."; }
    private NamespacedKey key(Branch branch) { return new NamespacedKey(plugin, "maestria/" + branch.id); }
    int rank(Player player, Branch branch) {
        var data = player.getPersistentDataContainer();
        var key = key(branch);
        if (data.has(key) && !data.has(key, PersistentDataType.INTEGER)) return -1;
        int rank = data.getOrDefault(key, PersistentDataType.INTEGER, 0);
        return rank >= 0 && rank <= 5 ? rank : -1;
    }
    private int bonusAt(int rank) { return rank <= 0 ? 0 : config().getIntegerList("maestria.bonos-por-rango").get(rank-1); }
    int bonus(Player player, Branch branch) { return bonusAt(rank(player,branch)); }
    private Quote quote(Player player, Branch branch) {
        int rank=rank(player, branch);
        if (rank < 0 || rank >= 5) return new Quote(rank, bonusAt(rank), bonusAt(rank), 0, "", 0);
        String base=path(branch);
        return new Quote(rank, bonusAt(rank), bonusAt(rank+1), config().getIntegerList(base+"monedas").get(rank),
                config().getString(base+"material-id"), config().getIntegerList(base+"cantidades").get(rank));
    }
    private String label(Branch branch) { return config().getString(path(branch)+"nombre"); }
    private Component line(String key, Object... bindings) {
        return TextService.render(config().getString("maestria.menu."+key,""), pairs(bindings)).decoration(TextDecoration.ITALIC,false);
    }
    private static Map<String,Object> pairs(Object... values) {
        Map<String,Object> map=new LinkedHashMap<>();
        for(int i=0;i<values.length;i+=2) map.put((String)values[i],values[i+1]);
        return map;
    }
    private boolean meets(Player p, Branch b) { return progression.meets(p,b.milestone)
            && (b != Branch.MITRILO || mining.mithrilContract(p)); }
    void open(Player player) {
        Holder holder = new Holder();
        holder.inventory=Bukkit.createInventory(holder,27,TextService.component(config().getString("maestria.menu.titulo")));
        for(Branch branch:Branch.values()) {
            Quote quote=quote(player,branch);
            holder.quotes.put(branch,quote);
            int slot=config().getInt(path(branch)+"slot");
            holder.slots.put(slot,branch);
            Material icon=Material.valueOf(config().getString(path(branch)+"icono"));
            ItemStack stack=new ItemStack(icon);
            var meta=stack.getItemMeta();
            meta.displayName(TextService.component(label(branch)).decoration(TextDecoration.ITALIC,false));
            List<Component> lore=new ArrayList<>();
            for(String text:config().getStringList(path(branch)+"descripcion"))
                lore.add(TextService.component(text).decoration(TextDecoration.ITALIC,false));
            lore.add(Component.empty());
            lore.add(line("rango","rango",Math.max(0,quote.rank())));
            lore.add(line("bono","actual",quote.bonus(),"siguiente",quote.nextBonus()));
            lore.add(line("efectiva","valor",mining.masteryPreview(player,branch)));
            lore.add(Component.empty());
            if(quote.rank()<0) lore.add(line("datos"));
            else if(!meets(player,branch)) {
                lore.add(line("bloqueada","nivel",progression.required(branch.milestone)));
                if(branch==Branch.MITRILO && !mining.mithrilContract(player)) lore.add(line("contrato"));
            } else if(quote.rank()==5) lore.add(line("maximo"));
            else {
                lore.add(line("costo"));
                lore.add(line("monedas","cantidad",quote.coins()));
                if(quote.amount()>0) lore.add(line("material","cantidad",quote.amount(),"material",config().getString(path(branch)+"material-nombre")));
                lore.add(line("comprar"));
            }
            meta.lore(lore); stack.setItemMeta(meta); holder.inventory.setItem(slot,stack);
        }
        ItemStack close=new ItemStack(Material.BARRIER);
        var meta=close.getItemMeta(); meta.displayName(line("cerrar")); close.setItemMeta(meta);
        holder.inventory.setItem(22,close);
        player.openInventory(holder.inventory);
    }
    @EventHandler public void click(InventoryClickEvent event) {
        if(!(event.getView().getTopInventory().getHolder() instanceof Holder holder))return;
        event.setCancelled(true);
        if(!(event.getWhoClicked() instanceof Player player)||event.getClick()!=ClickType.LEFT) return;
        int slot=event.getRawSlot();
        if(slot!=22&&!holder.slots.containsKey(slot))return;
        Bukkit.getScheduler().runTask(plugin,()->{
            if(!player.isOnline()||player.getOpenInventory().getTopInventory().getHolder()!=holder)return;
            if(slot==22){player.closeInventory();return;}
            Branch b=holder.slots.get(slot);
            purchase(player,b,holder.quotes.get(b));
            open(player);
        });
    }
    @EventHandler public void drag(InventoryDragEvent event) {
        if(event.getView().getTopInventory().getHolder() instanceof Holder)event.setCancelled(true);
    }
    void close() {
        for(Player p:Bukkit.getOnlinePlayers())
            if(p.getOpenInventory().getTopInventory().getHolder() instanceof Holder)p.closeInventory();
    }
    private void purchase(Player p,Branch b,Quote shown) {
        Quote q=quote(p,b);
        if(p.getGameMode()!=GameMode.SURVIVAL || !q.equals(shown) || q.rank()<0 || q.rank()>=5 || !meets(p,b))return;
        var jobs=((SpectreCorePlugin)plugin).jobsModule();
        ClaimJournal journal=jobs==null?null:jobs.purchaseJournal();
        String station="job:"+p.getUniqueId();
        if(journal==null||jobs.isPending(p)||journal.blocked(station)||!economy.available()) {
            p.sendMessage(Settings.message("tesoros","MiningMastery.no-disponible","<red>La mejora no está disponible. Inténtalo más tarde."));return;
        }
        ItemStack[] next=p.getInventory().getStorageContents();
        int remaining=q.amount();
        for(int i=0;i<next.length&&remaining>0;i++) {
            ItemStack item=next[i];
            if(item==null||!"MATERIAL".equals(mmo.type(item))||!q.material().equals(mmo.id(item)))continue;
            int use=Math.min(remaining,item.getAmount()); remaining-=use;
            if(use==item.getAmount())next[i]=null;
            else {next[i]=item.clone();next[i].setAmount(item.getAmount()-use);}
        }
        if(remaining>0) {
            p.sendMessage(Settings.message("tesoros","MiningMastery.materiales","<yellow>No tienes suficientes materiales."));return;
        }
        UUID token=journal.begin(station,p.getUniqueId(),"MINING_MASTERY",b.id+":"+(q.rank()+1)+":"+q.coins()+":"+q.material()+":"+q.amount(),1);
        if(token==null) {
            p.sendMessage(Settings.message("tesoros","MiningMastery.no-disponible","<red>La mejora no está disponible. Inténtalo más tarde."));return;
        }
        if(economy.withdraw(p,q.coins())!=EconomyBridge.Result.CONFIRMED) {
            if(!journal.finish(token))plugin.getLogger().severe("Maestría: revisar compra "+token);
            p.sendMessage(Settings.message("tesoros","MiningMastery.pago","<yellow>No se pudo confirmar el pago."));return;
        }
        try {
            p.getInventory().setStorageContents(next);
            p.getPersistentDataContainer().set(key(b),PersistentDataType.INTEGER,q.rank()+1);
            p.saveData();
            if(!journal.finish(token))throw new IllegalStateException("No se cerró el diario");
        } catch(RuntimeException failure) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE,"Maestría: revisar compra "+token,failure);
            p.sendMessage(Settings.message("tesoros","MiningMastery.revision","<red>Tu mejora necesita revisión. Avisa a administración."));return;
        }
        p.sendMessage(Settings.message("tesoros","MiningMastery.mejorada","<green>✦ Maestría mejorada al rango {rango}.","rango",q.rank()+1));
        p.playSound(p.getLocation(),Settings.sound("tesoros","MiningMastery.sound-mejora",Sound.ENTITY_PLAYER_LEVELUP),0.65f,1.25f);
    }
}
