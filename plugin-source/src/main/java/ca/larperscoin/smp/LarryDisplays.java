package ca.larperscoin.smp;

import java.util.*;
import java.nio.file.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.inventory.*;
import java.lang.reflect.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.Component;

final class LarryDisplays implements Listener, CommandExecutor {
    private final LarpersCoin plugin;
    private final NamespacedKey key;
    private final Map<String,Mannequin> bots = new LinkedHashMap<>();
    private final Set<TextDisplay> boards = new HashSet<>();

    LarryDisplays(LarpersCoin plugin) {
        this.plugin=plugin;
        registryFile=new java.io.File(plugin.getDataFolder(),"bots.yml");
        key=new NamespacedKey(plugin,"classement");
        for(String name:List.of("holo","fakeplayer")) {
            var cmd=Objects.requireNonNull(plugin.getCommand(name));
            cmd.setExecutor(this);
            cmd.setTabCompleter((sender,c,label,args)->{
                if(!sender.hasPermission("larpers.admin")) return List.of();
                List<String> choices=args.length==1 ? (name.equals("holo") ?
                    List.of("help","creer","retirer","actualiser") : List.of("help","ajouter","retirer","liste","vider","menu","suivre","stop","ici","tp","skin","soin","frapper","saluer","solde","donner","reprendre")) :
                    args.length==2 && name.equals("fakeplayer") && !args[0].equalsIgnoreCase("ajouter") ?
                    List.copyOf(bots.keySet()) : List.of();
                return choices.stream().filter(x->x.startsWith(args[args.length-1].toLowerCase(Locale.ROOT))).toList();
            });
        }
        Bukkit.getPluginManager().registerEvents(this,plugin);
        if(plugin.getConfig().getBoolean("network.auth-only",false))return;
        initialize();
        for(World world:Bukkit.getWorlds()) for(TextDisplay d:world.getEntitiesByClass(TextDisplay.class)) track(d);
        Bukkit.getScheduler().runTaskTimer(plugin,this::refresh,40L,600L);
    }

    private final Map<String,Bag> bags=new HashMap<>();

    private static final class Bag implements InventoryHolder {
        final String name;
        final Inventory inventory;
        Bag(String name){
            this.name=name;
            this.inventory=Bukkit.createInventory(this,45,Component.text("[Bot] "+name));
        }
        @Override public Inventory getInventory(){return inventory;}
    }

    List<String> botNames(){return List.copyOf(bots.keySet());}

    private Path file(String name){
        // Only names already validated by /fakeplayer ajouter reach the filesystem.
        return plugin.getDataFolder().toPath().resolve("bot-inventories").resolve("bot-"+name+".dat");
    }

    boolean openInventory(Player viewer,String input){
        String name=input.toLowerCase(Locale.ROOT);
        if(!bots.containsKey(name))return false;
        if(!plugin.authenticatedPlayer(viewer)||!viewer.hasPermission("larpers.staff")&&!plugin.isLpcAdmin(viewer)){
            viewer.sendMessage("Permission insuffisante.");return true;
        }
        Bag bag=loadBag(name);
        if(bag==null){viewer.sendMessage("Inventaire illisible.");return true;}
        viewer.sendMessage("Case 1 : main droite. Dernière ligne : bottes, jambes, torse, tête et main gauche.");
        viewer.openInventory(bag.inventory);
        if(!plugin.isLpcAdmin(viewer))viewer.sendMessage("Consultation seulement.");
        return true;
    }

    private Bag loadBag(String name){
        Bag bag=bags.get(name);
        if(bag==null){
            bag=new Bag(name);
            Path source=file(name);
            try{
                if(!Files.notExists(source)){
                    ItemStack[] contents=ItemStack.deserializeItemsFromBytes(Files.readAllBytes(source));
                    if(contents.length!=36&&contents.length!=45)throw new java.io.IOException("Taille inattendue");
                    bag.inventory.setContents(contents);
                }
            }catch(Exception error){
                plugin.getLogger().severe("Inventaire bot "+name+" illisible : "+error);
                return null;
            }
            bags.put(name,bag);
        }
        return bag;
    }

    private boolean save(Bag bag){
        Path target=file(bag.name);
        Path temp=target.resolveSibling(target.getFileName()+".tmp");
        try{
            Files.createDirectories(target.getParent());
            Files.write(temp,ItemStack.serializeItemsAsBytes(bag.inventory.getContents()));
            try{Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);}
            return true;
        }catch(Exception error){
            plugin.getLogger().severe("Échec de sauvegarde de l'inventaire bot "+bag.name+" : "+error);
            return false;
        }
    }

    private boolean editable(InventoryInteractEvent event){
        if(!(event.getView().getTopInventory().getHolder() instanceof Bag bag))return true;
        return bags.get(bag.name)==bag && bots.containsKey(bag.name)
            && event.getWhoClicked() instanceof Player p && plugin.isLpcAdmin(p) && plugin.authenticatedPlayer(p) && !plugin.watching(p);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void click(InventoryClickEvent event){if(!editable(event))event.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void drag(InventoryDragEvent event){if(!editable(event))event.setCancelled(true);}
    @EventHandler public void close(InventoryCloseEvent event){
        if(event.getInventory().getHolder() instanceof Bag bag && bags.get(bag.name)==bag && !save(bag))
            event.getPlayer().sendMessage("Échec de sauvegarde du bot. Vérifie le journal du serveur.");
    }

    private void track(TextDisplay d) {
        if(d.getPersistentDataContainer().has(key,PersistentDataType.BYTE))boards.add(d);
    }

    @EventHandler public void loaded(org.bukkit.event.world.EntitiesLoadEvent event) {
        for(Entity entity:event.getEntities())if(entity instanceof TextDisplay d)track(d);
    }

    @EventHandler public void unload(org.bukkit.event.world.EntitiesUnloadEvent event) {
        for(Entity entity:event.getEntities()) {
            if(entity instanceof TextDisplay d)boards.remove(d);
            if(entity instanceof Mannequin m)for(String name:List.copyOf(bots.keySet()))
                if(m.equals(bots.get(name)))remove(name);
        }
    }

    private void refresh() {
        boards.removeIf(d->!d.isValid());
        if(boards.isEmpty())return;
        String value=plugin.fortuneBoard();
        for(TextDisplay d:boards)if(!value.equals(d.getText()))d.setText(value);
    }

    private void board(Player p,String action) {
        if(action.equals("actualiser")){refresh();p.sendMessage("Classements actualisés.");return;}
        TextDisplay closest=boards.stream().filter(d->d.isValid() && d.getWorld().equals(p.getWorld()))
            .filter(d->d.getLocation().distanceSquared(p.getLocation())<=25)
            .min(Comparator.comparingDouble(d->d.getLocation().distanceSquared(p.getLocation()))).orElse(null);
        if(action.equals("retirer")){
            if(closest==null){p.sendMessage("Aucun classement dans un rayon de 5 blocs.");return;}
            boards.remove(closest);closest.remove();p.sendMessage("Classement retiré.");return;
        }
        if(!action.equals("creer")){p.sendMessage("/holo creer | retirer | actualiser");return;}
        if(closest!=null){p.sendMessage("Un classement existe déjà à proximité.");return;}
        TextDisplay d=p.getWorld().spawn(p.getLocation().add(0,2,0),TextDisplay.class,t->{
            t.getPersistentDataContainer().set(key,PersistentDataType.BYTE,(byte)1);
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setLineWidth(320);
            t.setShadowed(true);
            t.setPersistent(true);
            t.setText(plugin.fortuneBoard());
        });
        boards.add(d);p.sendMessage("Classement des fortunes créé.");
    }

    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        if(!(sender instanceof Player p)){sender.sendMessage("Commande en jeu uniquement.");return true;}
        if(!plugin.isLpcAdmin(p)||!plugin.authenticatedPlayer(p)||plugin.getConfig().getBoolean("network.auth-only",false)){
            p.sendMessage("Commande réservée aux administrateurs connectés sur le SMP.");return true;
        }
        String action=args.length==0?"":args[0].toLowerCase(Locale.ROOT);
        if(action.equals("help")){
            if(command.getName().equals("holo"))new LarryBooks("Hologrammes").add("Hologrammes",LarryBooks.HOLO).open(p);
            else new LarryBooks("Bots").add("Bots",LarryBooks.BOTS).add("Inventaires",LarryBooks.INVENTORY).add("Équipement",LarryBooks.EDIT).open(p);
            return true;
        }
        if(command.getName().equals("holo")){board(p,action);return true;}
        if(!ready){p.sendMessage("Registre des bots indisponible.");return true;}
        String name=args.length>=2?args[1].toLowerCase(Locale.ROOT):"";
        if(action.isEmpty()||action.equals("menu"))panel(p,name);
        else if(action.equals("liste"))p.sendMessage("Bots ("+bots.size()+") "+String.join(", ",bots.keySet()));
        else if(action.equals("vider")){for(String n:List.copyOf(bots.keySet()))remove(n);p.sendMessage("Bots retirés.");}
        else if(action.equals("ajouter")){
            if(!name.matches("[a-z0-9_]{3,16}")||bots.size()>=20||bots.containsKey(name)||Bukkit.getPlayerExact(name)!=null)
                p.sendMessage("Nom invalide, déjà utilisé ou limite de 20 bots atteinte.");
            else spawn(name,p.getLocation(),p);
        }else{
            Mannequin m=bots.get(name);
            if(m==null){p.sendMessage("Bot inconnu. Utilise /fakeplayer pour ouvrir le menu.");return true;}
            switch(action){
                case "retirer" -> {remove(name);p.sendMessage("Bot retiré.");}
                case "suivre" -> {following.put(name,p.getUniqueId());p.sendMessage("Le bot te suit.");}
                case "stop" -> {following.remove(name);m.setVelocity(new org.bukkit.util.Vector());}
                case "ici" -> {following.remove(name);m.teleport(p.getLocation());persist();}
                case "tp" -> p.teleport(m.getLocation());
                case "soin" -> m.setHealth(20);
                case "frapper" -> m.damage(4,p);
                case "saluer" -> m.swingMainHand();
                case "skin" -> {
                    if(args.length!=3||!args[2].matches("[A-Za-z0-9_]{3,16}"))p.sendMessage("/fakeplayer skin <bot> <pseudo Java>");
                    else{skin(m,args[2]);registry.set(name+".skin",args[2]);persist();p.sendMessage("Skin demandé.");}
                }
                case "solde" -> p.sendMessage(name+" • "+plugin.balance(account(name))+" Larry Coins");
                case "donner","reprendre" -> {
                    if(args.length!=3||!args[2].matches("[1-9][0-9]{0,8}"))p.sendMessage("Indique un montant entier positif.");
                    else if(plugin.changeBalanceSaved(account(name),Integer.parseInt(args[2])*(action.equals("donner")?1:-1))){
                        p.sendMessage("Nouveau solde "+plugin.balance(account(name)));
                        plugin.getLogger().info(p.getName()+" "+action+" "+name+" "+args[2]);
                    }else p.sendMessage("Solde insuffisant ou sauvegarde impossible.");
                }
                default -> p.sendMessage("Utilise /fakeplayer pour ouvrir le menu.");
            }
        }
        return true;
    }

    @EventHandler public void join(PlayerJoinEvent e) {
        Player p=e.getPlayer();
        remove(p.getName().toLowerCase(Locale.ROOT));
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            if(!p.isOnline())return;
            for(Mannequin m:bots.values())try{Tab.send(p,Tab.add(m));}
            catch(Exception ex){plugin.getLogger().warning("TAB "+ex);break;}
        },20L);
    }

    private boolean remove(String name) {
        Mannequin m=bots.remove(name);
        if(m==null)return false;
        Bag bag=bags.get(name);
        if(bag!=null){
            for(var viewer:List.copyOf(bag.inventory.getViewers()))viewer.closeInventory();
            if(save(bag))bags.remove(name);
        }
        following.remove(name);
        if(!stopping){registry.set(name+".active",false);persist();}
        if(m.isValid()&&!m.isDead())m.remove();
        for(Player viewer:Bukkit.getOnlinePlayers())try{Tab.send(viewer,Tab.remove(m));}
        catch(Exception ex){plugin.getLogger().warning("Retrait TAB "+ex);}
        return true;
    }

    void shutdown(){
        persist();stopping=true;
        for(String name:List.copyOf(bots.keySet()))remove(name);
        for(Bag bag:List.copyOf(bags.values()))if(save(bag))bags.remove(bag.name);
    }

    private final Map<String,UUID> following=new HashMap<>();
    private final org.bukkit.configuration.file.YamlConfiguration registry=new org.bukkit.configuration.file.YamlConfiguration();
    private final java.io.File registryFile;
    private boolean ready;
    private boolean stopping;


    private void initialize(){
        try{
            if(registryFile.exists())registry.load(registryFile);
            ready=true;
        }catch(Exception ex){plugin.getLogger().severe("Registre des bots illisible "+ex);return;}
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            for(String name:registry.getKeys(false))if(name.matches("[a-z0-9_]{3,16}")&&registry.getBoolean(name+".active")){
                try{
                    Location location=registry.getLocation(name+".location");
                    if(location!=null&&location.getWorld()!=null&&Bukkit.getPlayerExact(name)==null&&bots.size()<20)
                        spawn(name,location,null);
                }catch(Exception ex){plugin.getLogger().warning("Restauration "+name+" "+ex);}
            }
        },40L);
        Bukkit.getScheduler().runTaskTimer(plugin,this::move,5,5);
        Bukkit.getScheduler().runTaskTimer(plugin,this::persist,600,600);
    }

    private void persist(){
        if(!ready)return;
        bots.forEach((name,m)->{
            if(!m.isDead()){
                registry.set(name+".location",m.getLocation());
                registry.set(name+".health",m.getHealth());
            }
        });
        try{
            Path dst=registryFile.toPath(),tmp=dst.resolveSibling("bots.tmp");
            registry.save(tmp.toFile());
            try{Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING);}
        }catch(Exception ex){plugin.getLogger().severe("Sauvegarde des bots "+ex);}
    }

    private void skin(Mannequin m,String name){
        m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name(name).build());
    }

    private void spawn(String name,Location loc,Player creator){
        if(!ready||bots.containsKey(name)||bots.size()>=20||Bukkit.getPlayerExact(name)!=null)return;
        Bag bag=loadBag(name);
        if(bag==null){if(creator!=null)creator.sendMessage("Inventaire illisible.");return;}
        Mannequin m=loc.getWorld().spawn(loc,Mannequin.class,b->{
            b.setPersistent(false);b.setInvulnerable(false);b.setAI(false);b.setGravity(true);
            b.setCollidable(false);b.setSilent(true);b.setRemoveWhenFarAway(false);
            b.customName(Component.text("[Bot] "+name));b.setCustomNameVisible(true);b.setDescription(null);
            b.setHealth(Math.max(1,Math.min(20,registry.getDouble(name+".health",20))));
            String profile=registry.getString(name+".skin","");
            if(!profile.isEmpty())skin(b,profile);
        });
        bots.put(name,m);
        try{
            equip(m,bag);
            Object packet=Tab.add(m);
            for(Player viewer:Bukkit.getOnlinePlayers())Tab.send(viewer,packet);
            registry.set(name+".active",true);
            registry.set(name+".account",account(name).toString());
            persist();
            if(creator!=null)creator.sendMessage("Bot ajouté au monde et au TAB.");
        }catch(Exception ex){
            plugin.getLogger().warning("Création du bot "+ex);remove(name);
            if(creator!=null)creator.sendMessage("Création impossible, vérifie la console.");
        }
    }

    private void equip(Mannequin m,Bag b){
        var eq=m.getEquipment();
        if(eq==null)return;
        var slots=List.of(EquipmentSlot.HAND,EquipmentSlot.FEET,EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD,EquipmentSlot.OFF_HAND);
        int[] indexes={0,36,37,38,39,40};
        for(int i=0;i<indexes.length;i++){
            ItemStack item=b.inventory.getItem(indexes[i]);
            ItemStack previous=eq.getItem(slots.get(i));
            if(previous!=null&&previous.getType().isAir())previous=null;
            if(!Objects.equals(previous,item))eq.setItem(slots.get(i),item==null?null:item.clone());
        }
    }

    private void move(){
        for(String name:List.copyOf(bots.keySet())){
            Mannequin m=bots.get(name);
            if(m==null)continue;
            if(!m.isValid()){remove(name);continue;}
            Bag bag=bags.get(name);
            if(bag!=null)equip(m,bag);
            UUID id=following.get(name);
            if(id==null)continue;
            Player target=Bukkit.getPlayer(id);
            if(target==null||!plugin.isLpcAdmin(target)||!plugin.authenticatedPlayer(target)){following.remove(name);continue;}
            if(!target.getWorld().equals(m.getWorld())||m.getLocation().distanceSquared(target.getLocation())>400){
                m.teleport(target.getLocation());continue;
            }
            var delta=target.getLocation().toVector().subtract(m.getLocation().toVector()).setY(0);
            if(delta.lengthSquared()>4){
                m.setRotation(delta.toLocation(m.getWorld()).setDirection(delta).getYaw(),0);
                var step=delta.normalize().multiply(0.24);
                double y=m.getVelocity().getY();
                if(m.isOnGround()&&!m.getLocation().add(step.clone().multiply(3)).getBlock().isPassable())y=0.42;
                m.setVelocity(step.setY(y));
            }
        }
    }

    @EventHandler public void protectAt(org.bukkit.event.player.PlayerInteractAtEntityEvent e){
        if(bots.containsValue(e.getRightClicked()))e.setCancelled(true);
    }
    @EventHandler public void protect(org.bukkit.event.player.PlayerInteractEntityEvent e){
        if(bots.containsValue(e.getRightClicked()))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void death(org.bukkit.event.entity.EntityDeathEvent e){
        if(!(e.getEntity() instanceof Mannequin m))return;
        for(String name:List.copyOf(bots.keySet()))if(m.equals(bots.get(name))){
            e.getDrops().clear();e.setDroppedExp(0);
            registry.set(name+".health",20);
            remove(name);
            return;
        }
    }

    String accountName(UUID id){
        for(String name:registry.getKeys(false))if(id.toString().equals(registry.getString(name+".account")))return "[Bot] "+name;
        return null;
    }

    private static UUID account(String name){
        return UUID.nameUUIDFromBytes(("LarrySMP:bot:"+name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static final class Panel implements InventoryHolder{
        final Inventory inv=Bukkit.createInventory(this,27,Component.text("Larry • Gestion des bots"));
        final Map<Integer,String> actions=new HashMap<>();
        public Inventory getInventory(){return inv;}
        void button(int index,Material type,String text,String action){
            ItemStack item=new ItemStack(type);
            item.editMeta(meta->meta.displayName(Component.text(text)));
            inv.setItem(index,item);actions.put(index,action);
        }
    }
    private void panel(Player p,String name){
        Panel ui=new Panel();
        if(name.isEmpty()){
            int i=0;
            for(String n:bots.keySet())ui.button(i++,Material.PLAYER_HEAD,n,"menu "+n);
            ui.button(22,Material.EMERALD,"Créer un bot","ajouter Bot_"+UUID.randomUUID().toString().substring(0,6));
        }else if(bots.containsKey(name)){
            ui.button(10,Material.CHEST,"Inventaire de "+name,"invsee "+name);
            ui.button(11,Material.LEAD,"Me suivre","suivre "+name);
            ui.button(12,Material.BARRIER,"Arrêter","stop "+name);
            ui.button(13,Material.ENDER_PEARL,"Amener ici","ici "+name);
            ui.button(14,Material.GOLDEN_APPLE,"Soigner","soin "+name);
            ui.button(15,Material.GOLD_INGOT,"Solde "+plugin.balance(account(name))+" Larry Coins","solde "+name);
            ui.button(16,Material.REDSTONE,"Retirer le bot","retirer "+name);
            ui.button(22,Material.ARROW,"Retour","menu");
        }else{p.sendMessage("Bot inconnu.");return;}
        p.openInventory(ui.inv);
    }
    @EventHandler public void menuClick(InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof Panel ui))return;
        e.setCancelled(true);
        String action=ui.actions.get(e.getRawSlot());
        if(action==null||!(e.getWhoClicked() instanceof Player p)||!e.isLeftClick())return;
        Bukkit.getScheduler().runTask(plugin,()->{
            if(!p.isOnline()||p.getOpenInventory().getTopInventory().getHolder()!=ui||!plugin.authenticatedPlayer(p)||!plugin.isLpcAdmin(p))return;
            p.closeInventory();
            if(action.startsWith("invsee "))openInventory(p,action.substring(7));
            else onCommand(p,plugin.getCommand("fakeplayer"),"fakeplayer",action.split(" "));
        });
    }
    @EventHandler public void menuDrag(InventoryDragEvent e){
        if(e.getView().getTopInventory().getHolder() instanceof Panel)e.setCancelled(true);
    }

    // Paper 26.4.1, Mojang mappings. No synthetic login or modification of server counts.
    private static final class Tab {
        static final String GAME="net.minecraft.network.protocol.game.ClientboundPlayerInfo";
        static UUID id(Mannequin m){return UUID.nameUUIDFromBytes(("larry-tab-"+m.getUniqueId()).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        static Object remove(Mannequin m)throws Exception{
            return Class.forName(GAME+"RemovePacket").getConstructor(List.class).newInstance(List.of(id(m)));
        }
        @SuppressWarnings({"unchecked","rawtypes"})
        static Object add(Mannequin m)throws Exception{
            String root=GAME+"UpdatePacket";
            Class<?> entry=Class.forName(root+"$Entry");
            Class action=Class.forName(root+"$Action");
            EnumSet flags=EnumSet.noneOf(action);
            for(String flag:List.of("ADD_PLAYER","UPDATE_LISTED","UPDATE_DISPLAY_NAME","UPDATE_GAME_MODE","UPDATE_LATENCY"))
                flags.add(Enum.valueOf(action,flag));
            UUID uuid=id(m);
            String name=Objects.requireNonNull(m.getCustomName()).replace("[Bot] ","");
            RecordComponent[] fields=entry.getRecordComponents();
            Class<?>[] types=new Class<?>[fields.length];
            Object[] values=new Object[fields.length];
            for(int i=0;i<fields.length;i++){
                Class<?> t=types[i]=fields[i].getType();
                values[i]=switch(t.getName()){
                    case "java.util.UUID" -> uuid;
                    case "com.mojang.authlib.GameProfile" -> t.getConstructor(UUID.class,String.class).newInstance(uuid,name);
                    case "net.minecraft.network.chat.Component" -> t.getMethod("literal",String.class).invoke(null,"[Bot] "+name);
                    case "net.minecraft.world.level.GameType" -> t.getField("SURVIVAL").get(null);
                    case "boolean" -> true;
                    case "int" -> 0;
                    case "java.util.Optional" -> Optional.empty();
                    default -> null;
                };
            }
            Object row=entry.getConstructor(types).newInstance(values);
            return Class.forName(root).getConstructor(EnumSet.class,entry).newInstance(flags,row);
        }
        static void send(Player viewer,Object packet)throws Exception{
            Object handle=viewer.getClass().getMethod("getHandle").invoke(viewer);
            Object connection=handle.getClass().getField("connection").get(handle);
            connection.getClass().getMethod("send",Class.forName("net.minecraft.network.protocol.Packet")).invoke(connection,packet);
        }
    }
}
