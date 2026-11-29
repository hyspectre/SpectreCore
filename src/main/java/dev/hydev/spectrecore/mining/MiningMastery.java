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
public final class MiningMastery implements Listener {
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
        boolean processing;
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
    private boolean contractMet(Player p, Branch b) {
        return b != Branch.MITRILO || mining.mithrilContract(p);
    }
    private boolean matches(ItemStack item, Quote q) {
        return item != null && !item.getType().isAir() && item.getAmount()>0
                && "MATERIAL".equalsIgnoreCase(mmo.type(item)) && q.material().equalsIgnoreCase(mmo.id(item));
    }
    private int owned(ItemStack[] inventory, Quote q) {
        int sum=0;
        for(ItemStack item:inventory) if(matches(item,q)) sum+=item.getAmount();
        return sum;
    }
    private ClaimJournal journal(Player player) {
        if(!(plugin instanceof SpectreCorePlugin core) || core.jobsModule()==null
                || core.jobsModule().isPending(player))return null;
        ClaimJournal journal=core.jobsModule().purchaseJournal();
        return journal==null || journal.blocked("job:"+player.getUniqueId())?null:journal;
    }
    void open(Player player) { open(player,null,null); }
    private void open(Player player, Branch selected, Component feedback) {
        Holder holder = new Holder();
        var balance=economy.balance(player);
        boolean purchasesReady=journal(player)!=null && balance.isPresent();
        ItemStack[] inventory=player.getInventory().getStorageContents();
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
            else if(!progression.meets(player,branch.milestone) || !contractMet(player,branch)) {
                if(!progression.meets(player,branch.milestone)) {
                    if(progression.missingLevel(player,branch.milestone))
                        lore.add(line("bloqueada","nivel",progression.required(branch.milestone)));
                    else lore.add(TextService.component(progression.lockDetail(player,branch.milestone))
                            .decoration(TextDecoration.ITALIC,false));
                }
                if(!contractMet(player,branch)) lore.add(line("contrato"));
            } else if(quote.rank()==5) lore.add(line("maximo"));
            else {
                int count=owned(inventory,quote);
                lore.add(line("costo"));
                lore.add(line("monedas","cantidad",quote.coins()));
                if(quote.amount()>0) lore.add(line("material","cantidad",quote.amount(),"material",config().getString(path(branch)+"material-nombre")));
                if(player.getGameMode()==GameMode.SPECTATOR) lore.add(line("espectador"));
                else if(!purchasesReady) lore.add(line("no-disponible"));
                else {
                    if(balance.getAsDouble()<quote.coins())
                        lore.add(line("faltan-monedas","cantidad",(long)Math.ceil(quote.coins()-balance.getAsDouble())));
                    if(count<quote.amount())
                        lore.add(line("faltan-materiales","cantidad",quote.amount()-count));
                    if(balance.getAsDouble()>=quote.coins() && count>=quote.amount()) lore.add(line("comprar"));
                }
            }
            if(branch==selected && feedback!=null) {
                lore.add(Component.empty());
                lore.add(feedback.decoration(TextDecoration.ITALIC,false));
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
        if(!(event.getWhoClicked() instanceof Player player))return;
        int slot=event.getRawSlot();
        if(slot<0 || slot>=holder.inventory.getSize() || (slot!=22&&!holder.slots.containsKey(slot)))return;
        // Both ordinary mouse buttons work in custom inventories. Do not interpret
        // hotbar swaps, drops or double clicks as purchases.
        if(event.getClick()!=ClickType.LEFT && event.getClick()!=ClickType.RIGHT
                && event.getClick()!=ClickType.SHIFT_LEFT && event.getClick()!=ClickType.SHIFT_RIGHT)return;
        if(holder.processing)return;
        holder.processing=true;
        Bukkit.getScheduler().runTask(plugin,()->{
            try {
                if(!plugin.isEnabled()||!player.isOnline()||player.getOpenInventory().getTopInventory().getHolder()!=holder)return;
                if(slot==22){player.closeInventory();return;}
                Branch b=holder.slots.get(slot);
                Component result=purchase(player,b,holder.quotes.get(b));
                player.sendMessage(result);
                // Replace the quote after every attempt, displaying the answer on
                // the clicked item even if the chat is hidden by the inventory.
                if(player.isOnline() && player.getOpenInventory().getTopInventory().getHolder()==holder)
                    open(player,b,result);
            } finally { holder.processing=false; }
        });
    }
    @EventHandler public void drag(InventoryDragEvent event) {
        if(event.getView().getTopInventory().getHolder() instanceof Holder)event.setCancelled(true);
    }
    void close() {
        for(Player p:Bukkit.getOnlinePlayers())
            if(p.getOpenInventory().getTopInventory().getHolder() instanceof Holder)p.closeInventory();
    }
    private Component purchase(Player p,Branch b,Quote shown) {
        Quote q=quote(p,b);
        // Permanent upgrades are shop transactions, not ore extraction. Staff
        // can test purchases in creative; the same real prices and gates apply.
        if(p.getGameMode()==GameMode.SPECTATOR)
            return Settings.message("tesoros","MiningMastery.espectador","<yellow>No puedes comprar en modo espectador.");
        if(!q.equals(shown))
            return Settings.message("tesoros","MiningMastery.actualizada","<yellow>La oferta cambió. Revisa el costo y vuelve a hacer clic.");
        if(q.rank()<0)
            return Settings.message("tesoros","MiningMastery.datos","<red>Tu progreso no está disponible. Avisa a administración.");
        if(q.rank()>=5)
            return Settings.message("tesoros","MiningMastery.maximo","<green>Esta maestría ya alcanzó el rango máximo.");
        if(!progression.meets(p,b.milestone))
            return TextService.component(progression.lockDetail(p,b.milestone));
        if(!contractMet(p,b))
            return line("contrato");

        ClaimJournal journal=journal(p);
        String station="job:"+p.getUniqueId();
        var balance=economy.balance(p);
        if(journal==null)
            return Settings.message("tesoros","MiningMastery.pendiente","<yellow>Hay una operación pendiente o no disponible. Avisa a administración.");
        if(balance.isEmpty())
            return Settings.message("tesoros","MiningMastery.no-disponible","<red>La mejora no está disponible. Inténtalo más tarde.");
        if(balance.getAsDouble()<q.coins())
            return Settings.message("tesoros","MiningMastery.monedas","<yellow>Te faltan {cantidad} monedas.",
                    "cantidad",(long)Math.ceil(q.coins()-balance.getAsDouble()));
        ItemStack[] next=p.getInventory().getStorageContents();
        int remaining=q.amount();
        for(int i=0;i<next.length&&remaining>0;i++) {
            ItemStack item=next[i];
            if(!matches(item,q))continue;
            int use=Math.min(remaining,item.getAmount()); remaining-=use;
            if(use==item.getAmount())next[i]=null;
            else {next[i]=item.clone();next[i].setAmount(item.getAmount()-use);}
        }
        if(remaining>0)
            return Settings.message("tesoros","MiningMastery.materiales","<yellow>Te faltan {cantidad} {material}.",
                    "cantidad",remaining,"material",config().getString(path(b)+"material-nombre"));
        UUID token=journal.begin(station,p.getUniqueId(),"MINING_MASTERY",b.id+":"+(q.rank()+1)+":"+q.coins()+":"+q.material()+":"+q.amount(),1);
        if(token==null)
            return Settings.message("tesoros","MiningMastery.no-disponible","<red>La mejora no está disponible. Inténtalo más tarde.");
        if(economy.withdraw(p,q.coins())!=EconomyBridge.Result.CONFIRMED) {
            if(!journal.finish(token))plugin.getLogger().severe("Maestría: revisar compra "+token);
            return Settings.message("tesoros","MiningMastery.pago","<yellow>No se pudo confirmar el pago.");
        }
        try {
            p.getInventory().setStorageContents(next);
            p.getPersistentDataContainer().set(key(b),PersistentDataType.INTEGER,q.rank()+1);
            p.saveData();
            if(!journal.finish(token))throw new IllegalStateException("No se cerró el diario");
        } catch(RuntimeException failure) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE,"Maestría: revisar compra "+token,failure);
            return Settings.message("tesoros","MiningMastery.revision","<red>Tu mejora necesita revisión. Avisa a administración.");
        }
        p.playSound(p.getLocation(),Settings.sound("tesoros","MiningMastery.sound-mejora",Sound.ENTITY_PLAYER_LEVELUP),0.65f,1.25f);
        return Settings.message("tesoros","MiningMastery.mejorada","<green>✦ Maestría mejorada al rango {rango}.","rango",q.rank()+1);
    }
}
