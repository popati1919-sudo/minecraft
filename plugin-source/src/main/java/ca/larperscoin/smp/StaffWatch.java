package ca.larperscoin.smp;

import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

final class StaffWatch implements Listener, CommandExecutor {
    private final NamespacedKey key,sessionKey;
    private final Set<UUID> recoveryWarnings=new HashSet<>();
    private final JavaPlugin plugin;
    private final LarpersFeatures features;
    private static final Set<String> WATCH_COMMANDS=Set.of("helps","admin","rank","modo","tp","freeze","vanish","staffchat","ac","mute","unmute","ban","banip","ban-ip","kick","listban","banlist","pardon","pardon-ip");

    StaffWatch(JavaPlugin plugin,LarpersFeatures features) {
        this.plugin=plugin;
        this.features=features;
        key=new NamespacedKey(plugin,"staff_watch_return");sessionKey=new NamespacedKey(plugin,"staff_watch_session");
        for(String name:List.of("modo","tp")) plugin.getCommand(name).setExecutor(this);
        plugin.getCommand("modo").setTabCompleter((sender,cmd,alias,args)->
            sender.hasPermission("larpers.staff") && args.length==1 && "help".startsWith(args[0].toLowerCase(Locale.ROOT))
                ? List.of("help") : List.of());
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,()-> { for(Player p:Bukkit.getOnlinePlayers()) if(active(p) && !p.hasPermission("larpers.staff") && plugin instanceof LarpersCoin core&&core.authenticatedPlayer(p)) restore(p); },20L,20L);
    }
    boolean active(Player p) { return p.getPersistentDataContainer().has(key,PersistentDataType.STRING); }

    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args) {
        Player p=sender instanceof Player player ? player : null;
        if(p!=null&&plugin instanceof LarpersCoin core&&!core.authenticatedPlayer(p)){p.sendMessage("Authentification ou récupération requise.");return true;}
        if(cmd.getName().equals("tp")) {
            if(p!=null && active(p)) { follow(p,args);return true; }
            if(sender.hasPermission("minecraft.command.teleport"))
                return Bukkit.dispatchCommand(sender,"minecraft:teleport "+String.join(" ",args));
            sender.sendMessage("Active /modo pour rejoindre un joueur.");return true;
        }
        if(label.equalsIgnoreCase("mode") && !(args.length==1 && args[0].equalsIgnoreCase("help"))) {
            sender.sendMessage("Utilise /mode help pour le guide ou /modo pour entrer et sortir du service.");
            return true;
        }
        if(p==null) { sender.sendMessage("Commande en jeu.");return true; }
        if(args.length>0) {
            if(!p.hasPermission("larpers.staff")) {p.sendMessage("Guide réservé au staff.");return true;}
            if(args.length==1 && args[0].equalsIgnoreCase("help")) openGuide(p);
            else p.sendMessage("Utilise /modo ou /modo help.");
            return true;
        }
        if(plugin instanceof LarpersCoin core&&!core.authenticatedPlayer(p)){p.sendMessage("Authentification ou récupération requise.");return true;}
        if(active(p)) { restore(p);return true; }
        if(!p.hasPermission("larpers.staff") || plugin.getConfig().getBoolean("network.auth-only",false)) {
            p.sendMessage("Surveillance réservée au staff sur le SMP.");return true;
        }
        if(p.isDead() || p.isInsideVehicle() || p.isSleeping()) {
            p.sendMessage("Place-toi debout avant d’activer le mode.");return true;
        }
        p.closeInventory();
        var state=new YamlConfiguration();
        String session=UUID.randomUUID().toString();state.set("session",session);
        Location origin=p.getLocation();
        state.set("world",origin.getWorld().getUID().toString());
        state.set("x",origin.getX());state.set("y",origin.getY());state.set("z",origin.getZ());
        state.set("yaw",origin.getYaw());state.set("pitch",origin.getPitch());
        state.set("mode",p.getGameMode().name());
        state.set("flight",p.getAllowFlight());
        state.set("flying",p.isFlying());
        state.set("hidden",features.isVanished(p));
        state.set("level",p.getLevel());
        state.set("exp",p.getExp());
        state.set("food",p.getFoodLevel());
        state.set("saturation",p.getSaturation());
        state.set("health",p.getHealth());
        state.set("effects",new ArrayList<>(p.getActivePotionEffects()));
        state.set("slot",p.getInventory().getHeldItemSlot());
        var items=p.getInventory().getContents();
        for(int i=0;i<items.length;i++)
            if(items[i]!=null && !items[i].getType().isAir())
                state.set("item."+i,Base64.getEncoder().encodeToString(items[i].serializeAsBytes()));
        String serialized=state.saveToString();
        try {
            var dir=plugin.getDataFolder().toPath().resolve("staff-recovery");
            java.nio.file.Files.createDirectories(dir);
            var backup=dir.resolve(p.getUniqueId()+"-"+session+".yml");
            var tmp=java.nio.file.Files.createTempFile(dir,"snapshot-",".tmp");
            try {
                try(var channel=java.nio.channels.FileChannel.open(tmp,java.nio.file.StandardOpenOption.WRITE)){
                    var bytes=java.nio.ByteBuffer.wrap(serialized.getBytes(java.nio.charset.StandardCharsets.UTF_8));while(bytes.hasRemaining())channel.write(bytes);channel.force(true);
                }
                try{java.nio.file.Files.move(tmp,backup,java.nio.file.StandardCopyOption.ATOMIC_MOVE);}catch(java.nio.file.AtomicMoveNotSupportedException ex){java.nio.file.Files.move(tmp,backup);}
            } finally {java.nio.file.Files.deleteIfExists(tmp);}
        } catch(java.io.IOException ex){p.sendMessage("Sauvegarde de sécurité impossible; mode annulé.");return true;}
        if (!sendDebugMode(p, true)) {
            p.sendMessage("Masquage des coordonnées indisponible. Surveillance annulée.");
            return true;
        }
        p.getPersistentDataContainer().set(sessionKey,PersistentDataType.STRING,session);
        p.getPersistentDataContainer().set(key,PersistentDataType.STRING,serialized);
        p.getInventory().clear();
        p.setGameMode(GameMode.SPECTATOR);
        features.setVanished(p,true);
        p.saveData();
        p.sendMessage("Surveillance active. /tp <joueur>, /freeze <joueur>, /vanish. Retape /modo pour revenir.");
        return true;
    }
    private void openGuide(Player p) {
        ItemStack book=new ItemStack(Material.WRITTEN_BOOK);
        var meta=(org.bukkit.inventory.meta.BookMeta)book.getItemMeta();
        meta.setTitle("Guide modo");
        meta.setAuthor("Larry SMP");
        meta.addPage(
            "§2Surveiller un joueur§r\n\n1. Tape /modo.\n2. Tape /tp Alex pour observer Alex.\n3. Retape /modo pour rentrer.\n\nRemplace Alex par le pseudo exact du joueur.",
            "§2Entrer en service§r\n\nSur le SMP, /modo garde ta position, ton armure, ta main gauche et ton inventaire. Tu passes en spectateur avec le vanish actif.\n\n/admin ouvre ton menu.",
            "§2Observer§r\n\n/tp Alex te rapproche du joueur connecté. Sur Java, les coordonnées sont masquées dans F3. Les admins peuvent consulter le journal des visites.",
            "§2Outils en service§r\n\n/vanish change ta visibilité.\n/staffchat <message> parle au staff.\n/helps ouvre le guide joueur.",
            "§2Inventaire§r\n\n/invsee Alex permet de consulter les objets du joueur hors surveillance. Les modifications sont réservées aux admins hors service.",
            "§2Aide rapide§r\n\n/helps modo : ce livre.\n/helps clan : règles du clan.\n/helps quetes : objectifs.\n/helps economie : commerce.",
            "§2Immobiliser§r\n\n/freeze Alex bloque ses déplacements. Retape /freeze Alex pour le libérer.\n\nLibère le joueur à la fin de la vérification.",
            "§2Lire les alertes§r\n\n/ac alerts active ou coupe tes alertes.\n/ac info Alex montre son compteur.\n/ac log montre les alertes récentes.\n/ac top affiche le classement.\n/ac status affiche l’état.",
            "§2Modérer le chat§r\n\n/mute Alex spam coupe son chat public. Exemple temporaire : /mute Alex 30m spam. Les admins peuvent sanctionner un compte hors ligne.\n/unmute Alex lui rend la parole, même hors ligne.\n/kick Alex <raison> le déconnecte du SMP.",
            "§2Bannir du SMP§r\n\n/ban Alex <raison> bannit le joueur.\n/pardon Alex le débannit.\n/listban players liste les bans de joueurs.",
            "§2Bannir une IP§r\n\n/banip Alex <raison> bannit son adresse. Plusieurs joueurs peuvent la partager.\n/listban ips liste ces bans.\n/pardon-ip <IP> retire le ban.",
            "§2Fin de service§r\n\nRetape /modo pour retrouver ta position et ton inventaire. Si tu te déconnectes, le retour se fait après authentification à ta reconnexion.\n\nHors surveillance, /invsee Alex ouvre son inventaire.\n/modo help rouvre ce guide."
        );
        GuideIndex.prepend(meta);
        book.setItemMeta(meta);
        p.openBook(book);
    }

    // Paper 26.3 does not expose the per-client debug status through EntityEffect.
    private boolean sendDebugMode(Player player, boolean reduced) {
        try {
            Object handle = player.getClass().getMethod("getHandle").invoke(player);
            Object connection = handle.getClass().getField("connection").get(handle);
            Class<?> events = Class.forName("net.minecraft.world.entity.EntityEvent");
            byte status = events.getField(reduced ? "REDUCED_DEBUG_INFO" : "FULL_DEBUG_INFO").getByte(null);
            Object packet = Class.forName("net.minecraft.network.protocol.game.ClientboundEntityEventPacket")
                .getConstructor(Class.forName("net.minecraft.world.entity.Entity"), byte.class)
                .newInstance(handle, status);
            connection.getClass().getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"))
                .invoke(connection, packet);
            return true;
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Affichage F3 de " + player.getName() + " : " + ex);
            return false;
        }
    }

    @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (active(player)) sendDebugMode(player, true);
    }

    @EventHandler public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (active(player)) sendDebugMode(player, true);
    }

    private void follow(Player p,String[] args) {
        if(!p.hasPermission("larpers.staff")) {restore(p);return;}
        Player target=args.length==1 ? Bukkit.getPlayerExact(args[0]) : null;
        if(target==null || target==p) {p.sendMessage("Utilise /tp <joueur connecté>.");return;}
        if(p.teleport(target.getLocation())) {
            features.startVisit(p,target);
            p.sendMessage("Surveillance de "+target.getName()+".");
        }
    }
    private YamlConfiguration validateSnapshot(String raw,int size) throws Exception {
        var state=new YamlConfiguration();
        state.loadFromString(raw);
        GameMode.valueOf(state.getString("mode"));
        for(int i=0;i<size;i++){
            String bytes=state.getString("item."+i);
            if(bytes!=null)ItemStack.deserializeBytes(Base64.getDecoder().decode(bytes));
        }
        return state;
    }
    private java.nio.file.Path backupPath(Player p,String session){
        UUID.fromString(session);
        return plugin.getDataFolder().toPath().resolve("staff-recovery").resolve(p.getUniqueId()+"-"+session+".yml");
    }
    private YamlConfiguration readSnapshot(Player p) throws Exception {
        String session=p.getPersistentDataContainer().get(sessionKey,PersistentDataType.STRING);
        try{
            var state=validateSnapshot(p.getPersistentDataContainer().get(key,PersistentDataType.STRING),p.getInventory().getSize());
            if(!Objects.equals(session,state.getString("session")))throw new IllegalStateException("Session incohérente");
            return state;
        }catch(Exception ex){
            if(session==null)throw new IllegalStateException("Ancienne sauvegarde sans identifiant; vérification manuelle requise",ex);
            var backup=backupPath(p,session);
            if(!java.nio.file.Files.exists(backup))backup=backup.getParent().resolve("completed").resolve(backup.getFileName());
            var state=validateSnapshot(java.nio.file.Files.readString(backup),p.getInventory().getSize());
            if(!session.equals(state.getString("session")))throw new IllegalStateException("Sauvegarde d'une autre session");
            return state;
        }
    }
    private void restore(Player p) {
        try {
            var state=readSnapshot(p);
            Location location=null;
            if(state.contains("world")) {
                World world=Bukkit.getWorld(UUID.fromString(state.getString("world")));
                if(world!=null)location=new Location(world,state.getDouble("x"),state.getDouble("y"),state.getDouble("z"),(float)state.getDouble("yaw"),(float)state.getDouble("pitch"));
            }else location=state.getLocation("position");
            GameMode mode=GameMode.valueOf(state.getString("mode"));
            ItemStack[] items=new ItemStack[p.getInventory().getSize()];
            for(int i=0;i<items.length;i++) {
                String bytes=state.getString("item."+i);
                if(bytes!=null) items[i]=ItemStack.deserializeBytes(Base64.getDecoder().decode(bytes));
            }
            if(location==null || location.getWorld()==null || !p.teleport(location)) {
                if(p.teleport(p.getWorld().getSpawnLocation())) p.sendMessage("Point de retour indisponible : retour au spawn.");
                else {
                    p.sendMessage("Retour refusé. Surveillance maintenue. Réessaie /modo.");
                    return;
                }
            }
            features.endVisit(p);
            p.setGameMode(mode);
            p.setAllowFlight(state.getBoolean("flight"));
            p.setFlying(state.getBoolean("flying") && p.getAllowFlight());
            p.getInventory().setHeldItemSlot(Math.max(0,Math.min(8,state.getInt("slot"))));
            if(state.contains("level")) p.setLevel(state.getInt("level"));
            if(state.contains("exp")) p.setExp((float)state.getDouble("exp"));
            if(state.contains("food")) p.setFoodLevel(state.getInt("food"));
            if(state.contains("saturation")) p.setSaturation((float)state.getDouble("saturation"));
            if(state.contains("health")) p.setHealth(Math.max(0.1,Math.min(p.getMaxHealth(),state.getDouble("health"))));
            if(state.contains("effects")) {
                for(var effect:p.getActivePotionEffects()) p.removePotionEffect(effect.getType());
                for(Object effect:state.getList("effects",List.of())) if(effect instanceof org.bukkit.potion.PotionEffect potion) p.addPotionEffect(potion);
            }
            features.setVanished(p,state.getBoolean("hidden"));
            p.getInventory().setContents(items);
            String session=state.getString("session");
            NamespacedKey receipt=new NamespacedKey(plugin,"modo_restore_"+(session==null?UUID.randomUUID().toString():session));
            p.getPersistentDataContainer().set(receipt,PersistentDataType.BYTE,(byte)1);
            p.getPersistentDataContainer().remove(key);p.getPersistentDataContainer().remove(sessionKey);
            sendDebugMode(p, Boolean.TRUE.equals(p.getWorld().getGameRuleValue(GameRule.REDUCED_DEBUG_INFO)));
            p.saveData();
            if(!verifyReceipt(p,receipt)){p.kickPlayer("Sauvegarde modo non confirmée. Reconnecte-toi ou contacte un administrateur.");throw new java.io.IOException("Reçu de restauration absent");}
            if(session!=null){try{var backup=backupPath(p,session);if(java.nio.file.Files.exists(backup)){var archive=backup.getParent().resolve("completed");java.nio.file.Files.createDirectories(archive);java.nio.file.Files.move(backup,archive.resolve(backup.getFileName()));}}catch(java.io.IOException ex){plugin.getLogger().warning("Archive modo: "+ex.getMessage());}}
            p.getPersistentDataContainer().remove(receipt);p.saveData();
            recoveryWarnings.remove(p.getUniqueId());
            p.sendMessage("Retour à ta position. Inventaire restauré.");
        } catch(Exception ex) {
            if(recoveryWarnings.add(p.getUniqueId())) {
                plugin.getLogger().warning("Retour modo de "+p.getName()+" : "+ex.getMessage());
                p.sendMessage("Retour impossible. Sauvegarde conservée dans staff-recovery; contacte un admin.");
            }
        }
    }
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=true)
    public void command(PlayerCommandPreprocessEvent e) {
        if(!active(e.getPlayer())) return;
        if(plugin instanceof LarpersCoin core&&!core.authenticatedPlayer(e.getPlayer()))return;
        String[] parts=e.getMessage().substring(1).trim().split("\\s+");
        String name=parts[0].toLowerCase(Locale.ROOT);
        if(!e.getPlayer().hasPermission("larpers.staff")) {
            e.setCancelled(true);
            restore(e.getPlayer());
            return;
        }
        if(name.equals("tp")) {
            e.setCancelled(true);
            follow(e.getPlayer(),Arrays.copyOfRange(parts,1,parts.length));
        } else if(!WATCH_COMMANDS.contains(name) && !(name.equals("mode") && parts.length==2 && parts[1].equalsIgnoreCase("help"))) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("Quitte la surveillance avec /modo pour utiliser cette commande.");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void inventoryClick(org.bukkit.event.inventory.InventoryClickEvent e) {
        if(e.getWhoClicked() instanceof Player p && active(p) && (e.getClickedInventory()==p.getInventory() || e.isShiftClick() || e.getClick()==org.bukkit.event.inventory.ClickType.NUMBER_KEY || e.getClick()==org.bukkit.event.inventory.ClickType.SWAP_OFFHAND || e.getClick()==org.bukkit.event.inventory.ClickType.DOUBLE_CLICK)) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void inventoryDrag(org.bukkit.event.inventory.InventoryDragEvent e) {
        if(e.getWhoClicked() instanceof Player p && active(p)) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void pickup(org.bukkit.event.entity.EntityPickupItemEvent e) {
        if(e.getEntity() instanceof Player p && active(p)) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void drop(PlayerDropItemEvent e) {
        if(active(e.getPlayer())) e.setCancelled(true);
    }
    boolean recoverAuthenticated(Player p){if(active(p))restore(p);return p.isOnline()&&!active(p)&&!recoveryWarnings.contains(p.getUniqueId());}
    private boolean verifyReceipt(Player p,NamespacedKey key)throws java.io.IOException{
        if(Bukkit.getWorlds().isEmpty())return false;
        var world=Bukkit.getWorlds().getFirst().getWorldFolder().toPath().toAbsolutePath().normalize();
        for(String layout:List.of("players/data","playerdata")){
            var root=world;
            for(int depth=0;root!=null&&depth<5;depth++,root=root.getParent()){
                var file=root.resolve(layout).resolve(p.getUniqueId()+".dat");
                if(java.nio.file.Files.isRegularFile(file)&&PlayerReceipt.exists(file,key.toString()))return true;
            }
        }
        return false;
    }
    @EventHandler public void quit(PlayerQuitEvent e) {
        features.endVisit(e.getPlayer());
        // Do not restore an unverified session during disconnect. The snapshot is persisted on entry.
        recoveryWarnings.remove(e.getPlayer().getUniqueId());
    }
    void shutdown() {
        for(Player p:Bukkit.getOnlinePlayers()) if(active(p)&&plugin instanceof LarpersCoin core&&core.authenticatedPlayer(p)) restore(p);
    }
}
