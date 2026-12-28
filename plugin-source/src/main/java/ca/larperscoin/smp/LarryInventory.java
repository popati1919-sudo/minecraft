package ca.larperscoin.smp;

import java.nio.file.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import net.kyori.adventure.text.Component;

/** Snapshots use slots 0..40 followed by the 27 ender chest slots. */
final class LarryInventory implements Listener,CommandExecutor {
    private final LarpersCoin core;
    private final Path dir;
    private final Set<UUID> joining=new HashSet<>();
    private final Set<UUID> blocked=new HashSet<>();
    private final Set<View> views=new HashSet<>();
    private static final int SIZE=68;

    LarryInventory(LarpersCoin core){
        this.core=core;
        dir=core.getDataFolder().toPath().resolve("invsee");
        for(String label:List.of("invsee","endersee")){
            var cmd=Objects.requireNonNull(core.getCommand(label));
            cmd.setExecutor(this);
            cmd.setTabCompleter((sender,c,alias,args)->{
                if(args.length!=1||!allowed(sender))return List.of();
                var names=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
                for(Player p:Bukkit.getOnlinePlayers())if(!(sender instanceof Player v)||v.canSee(p))names.add(p.getName());
                if(label.equals("invsee"))names.addAll(core.botNames());
                return names.stream().filter(n->n.toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
            });
        }
        Bukkit.getPluginManager().registerEvents(this,core);
        Bukkit.getScheduler().runTaskTimer(core,this::tick,10,10);
    }

    private static boolean allowed(CommandSender p){
        return p.isOp()||p.hasPermission("larpers.staff")||p.hasPermission("larpers.admin");
    }
    private static ItemStack copy(ItemStack s){return s==null||s.getType().isAir()?null:s.clone();}
    private static ItemStack[] read(Player p){
        ItemStack[] a=new ItemStack[SIZE];
        for(int i=0;i<SIZE;i++)a[i]=copy(i<41?p.getInventory().getItem(i):p.getEnderChest().getItem(i-41));
        return a;
    }
    private static void put(Player p,int i,ItemStack item){
        if(i<41)p.getInventory().setItem(i,copy(item));
        else p.getEnderChest().setItem(i-41,copy(item));
    }
    private Path file(UUID id,String suffix){return dir.resolve(id+suffix);}
    private ItemStack[] load(UUID id,String suffix)throws Exception{
        var items=ItemStack.deserializeItemsFromBytes(Files.readAllBytes(file(id,suffix)));
        if(items.length!=SIZE)throw new java.io.IOException("Inventaire incomplet");
        for(int i=0;i<SIZE;i++)items[i]=copy(items[i]);
        return items;
    }
    private void store(UUID id,String suffix,ItemStack[] items)throws Exception{
        Files.createDirectories(dir);
        Path tmp=file(id,".tmp"),dst=file(id,suffix);
        Files.write(tmp,ItemStack.serializeItemsAsBytes(items));
        try{Files.move(tmp,dst,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
        catch(AtomicMoveNotSupportedException ex){Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING);}
    }

    private static final class View implements InventoryHolder{
        final UUID id;
        final boolean ender,offline;
        final Inventory inv;
        ItemStack[] state;
        View(OfflinePlayer target,boolean ender,boolean offline){
            id=target.getUniqueId();this.ender=ender;this.offline=offline;
            inv=Bukkit.createInventory(this,ender?27:45,Component.text((ender?"Ender • ":"Sac • ")+target.getName()+(offline?" (hors ligne)":"")));
        }
        public Inventory getInventory(){return inv;}
        void show(ItemStack[] a){
            state=a;
            for(int i=0;i<(ender?27:41);i++)inv.setItem(i,copy(a[ender?41+i:i]));
        }
        void close(){for(var viewer:List.copyOf(inv.getViewers()))viewer.closeInventory();}
    }

    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(!(sender instanceof Player p)||!allowed(p)||!core.authenticatedPlayer(p))return true;
        boolean ender=command.getName().equals("endersee");
        if(args.length!=1){p.sendMessage("/"+label+" <pseudo>");return true;}
        Player online=Bukkit.getPlayerExact(args[0]);
        if(online==null&&!ender&&core.openBotInventory(p,args[0]))return true;
        OfflinePlayer target=online!=null?online:Bukkit.getOfflinePlayerIfCached(args[0]);
        if(target==null){p.sendMessage("Pseudo inconnu sur ce serveur.");return true;}
        open(p,target,ender);
        return true;
    }

    void open(Player p,OfflinePlayer target,boolean ender){
        if(!allowed(p)||!core.authenticatedPlayer(p))return;
        UUID id=target.getUniqueId();
        if(p.getUniqueId().equals(id)){p.sendMessage("Utilise ton propre inventaire ou coffre.");return;}
        if(blocked.contains(id)||joining.contains(id)||core.hasPending(id)||Files.exists(file(id,".conflict"))){p.sendMessage("Données en cours de vérification ou en conflit.");return;}
        Player live=target.getPlayer();
        if(live!=null&&(!core.authenticatedPlayer(live)||core.watching(live))){p.sendMessage("Inventaire temporairement indisponible.");return;}
        View view=new View(target,ender,live==null);
        if(live==null){
            if(Files.notExists(file(id,".base"))){p.sendMessage("Aucune sauvegarde disponible. Le joueur doit se connecter puis quitter une fois.");return;}
            try{view.show(load(id,Files.exists(file(id,".pending"))?".pending":".base"));}
            catch(Exception e){p.sendMessage("Lecture impossible. Aucun changement.");return;}
        }else view.show(read(live));
        if(p.openInventory(view.inv)!=null)views.add(view);
        p.sendMessage(core.isLpcAdmin(p)?"Clic gauche pour échanger une pile avec le curseur.":"Consultation uniquement.");
        if(!ender)p.sendMessage("Dernière ligne • bottes, jambières, plastron, casque, main gauche.");
        if(live==null)p.sendMessage("Les changements seront vérifiés à la prochaine connexion.");
    }

    @EventHandler public void close(InventoryCloseEvent e){
        if(e.getInventory().getHolder() instanceof View v)views.remove(v);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void drag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof View)e.setCancelled(true);}

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void click(InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof View v))return;
        if(!(e.getWhoClicked() instanceof Player p)||!views.contains(v)||!core.isLpcAdmin(p)||!core.authenticatedPlayer(p)
            ||core.watching(p)||blocked.contains(v.id)||joining.contains(v.id)||core.hasPending(v.id)){e.setCancelled(true);return;}
        if(e.getClickedInventory()!=null&&e.getClickedInventory().equals(p.getInventory())&&(e.getClick()==ClickType.LEFT||e.getClick()==ClickType.RIGHT))return;
        e.setCancelled(true);
        int raw=e.getRawSlot();
        if(e.getClick()!=ClickType.LEFT||raw<0||raw>=(v.ender?27:41))return;
        int slot=v.ender?41+raw:raw;
        ItemStack in=copy(e.getCursor());
        if(in!=null&&slot>=36&&slot<=39){
            EquipmentSlot required=List.of(EquipmentSlot.FEET,EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD).get(slot-36);
            if(in.getAmount()!=1||in.getType().getEquipmentSlot()!=required){p.sendMessage("Pièce d’armure incompatible.");return;}
        }
        Player live=Bukkit.getPlayer(v.id);
        if(v.offline!=(live==null)||live!=null&&(!core.authenticatedPlayer(live)||core.watching(live)))return;
        try{
            ItemStack[] current=live!=null?read(live):load(v.id,Files.exists(file(v.id,".pending"))?".pending":".base");
            ItemStack out=current[slot];
            if(!Objects.equals(out,v.state[slot])){v.show(current);p.sendMessage("Case modifiée, réessaie.");return;}
            if(Objects.equals(in,out))return;
            current[slot]=in;
            if(live==null)store(v.id,".pending",current);
            else put(live,slot,in);
            p.setItemOnCursor(copy(out));
            v.show(current);
            core.getLogger().info("invsee "+p.getName()+" -> "+v.id+" case "+slot+" hors ligne="+v.offline);
        }catch(Exception failure){core.getLogger().severe("invsee "+failure);p.sendMessage("Erreur d’inventaire, consulte la console.");}
    }

    @EventHandler(priority=EventPriority.LOWEST) public void join(PlayerJoinEvent event){
        UUID id=event.getPlayer().getUniqueId();
        for(View v:List.copyOf(views))if(v.id.equals(id))v.close();
        if(Files.exists(file(id,".conflict"))){blocked.add(id);return;}
        if(Files.exists(file(id,".pending"))){joining.add(id);apply(event.getPlayer());}
        else try{Files.deleteIfExists(file(id,".base"));}catch(Exception ex){blocked.add(id);}
    }

    private void apply(Player live){
            UUID id=live.getUniqueId();
            if(core.hasPending(id)||core.watching(live)){blocked.add(id);core.getLogger().warning("invsee suspendu "+id);return;}
            joining.remove(id);
            blocked.remove(id);
            try{
                ItemStack[] before=load(id,".base"),after=load(id,".pending"),actual=read(live);
                int conflict=AntiDuplication.inventoryConflict(before,after,actual);
                if(conflict>=0){
                    store(id,".conflict",actual);
                    throw new IllegalStateException("Conflit case "+conflict);
                }
                for(int i=0;i<SIZE;i++)if(!Objects.equals(before[i],after[i]))put(live,i,after[i]);
                live.saveData();
                Files.delete(file(id,".pending"));
                Files.deleteIfExists(file(id,".base"));
                live.sendMessage("Ton inventaire a été mis à jour par l’administration.");
            }catch(Exception ex){
                blocked.add(id);
                core.getLogger().severe("invsee en attente "+id+" : "+ex);
                Bukkit.broadcast("Conflit invsee pour "+live.getName()+". Vérifie le dossier invsee.","larpers.admin");
            }
        }
    private void tick(){
        for(View v:List.copyOf(views))if(!v.offline){
            Player t=Bukkit.getPlayer(v.id);
            if(t==null||!core.authenticatedPlayer(t)||core.watching(t)){v.close();continue;}
            var items=read(t);
            if(!Arrays.equals(items,v.state))v.show(items);
        }
    }

    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent event){
        Player p=event.getPlayer();UUID id=p.getUniqueId();
        for(View v:List.copyOf(views))if(v.id.equals(id))v.close();
        joining.remove(id);
        if(blocked.contains(id)||Files.exists(file(id,".pending")))return;
        try{
            if(core.watching(p)||core.hasPending(id))Files.deleteIfExists(file(id,".base"));
            else store(id,".base",read(p));
        }catch(Exception ex){blocked.add(id);core.getLogger().severe("invsee sauvegarde "+id+" "+ex);}
    }
    void shutdown(){for(View v:List.copyOf(views))v.close();}
}
