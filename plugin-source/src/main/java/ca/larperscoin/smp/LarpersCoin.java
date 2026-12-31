package ca.larperscoin.smp;

import ac.grim.grimac.api.GrimAbstractAPI;
import ac.grim.grimac.api.GrimAPIProvider;
import ac.grim.grimac.api.GrimUser;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.entity.Projectile;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class LarpersCoin extends JavaPlugin implements Listener, org.bukkit.command.CommandExecutor, TabCompleter {
    private static final class InvseeHolder implements InventoryHolder {
        private final UUID targetId;
        String bot;
        int selected=-1;
        ItemStack expected;
        InvseeHolder(UUID targetId) { this.targetId = targetId; }
        UUID targetId() { return targetId; }
        @Override public Inventory getInventory() { return null; }
    }
    @Override
    public org.bukkit.generator.ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        if (!"empty".equalsIgnoreCase(id)) return null;
        return new org.bukkit.generator.ChunkGenerator() {
            @Override
            public org.bukkit.generator.ChunkGenerator.ChunkData generateChunkData(
                    org.bukkit.World world, java.util.Random random, int chunkX, int chunkZ, BiomeGrid biome) {
                ChunkData data = createChunkData(world);
                // Générateur entièrement vide: aucune plateforme ni décoration.
                return data;
            }
        };
    }
    private YamlConfiguration data;
    private LarpersFeatures features;
    private LarpersAntiCheat antiCheat;
    private LarpersWebDashboard webDashboard;
    private LarpersAuth auth;
    private LarrySmpSpawn smpSpawn;
    private java.util.function.Predicate<org.bukkit.Location> ritualZone;
    public void registerRitualZone(java.util.function.Predicate<org.bukkit.Location> zone){ritualZone=zone;}
    public boolean ritualReady(Player p){return isEconomyPlayer(p)&&!features.watching(p);}
    public boolean ritualTravel(Player p){return ritualReady(p)&&!travel.blocked(p);}
    public boolean canBuyRitual(Player p){return canBuyRitual(p,1000000000L);}
    public boolean canBuyRitual(Player p,long cost){return cost>0&&cost<=10000000000L&&ritualReady(p)&&balance(p.getUniqueId())>=cost;}
    public boolean ritualAuthenticated(Player p){return authenticatedPlayer(p);}
    public void returnFromPact(Player p){if(smpSpawn!=null)smpSpawn.command(p);}
    public int pactNumber(UUID id){return data.getInt("pacts.players."+id,0);}
    public boolean togglePact(Player p){
        String path="pacts.hidden."+p.getUniqueId();
        boolean hidden=data.getBoolean(path);
        data.set(path,!hidden);
        if(saveData())return true;
        data.set(path,hidden);return false;
    }
    public boolean buyRitual(Player p){
        return buyRitual(p,1000000000L,UUID.randomUUID());
    }
    public boolean buyRitual(Player p,long cost,UUID receipt){
        String tx="pacts.receipts."+receipt;
        if(data.contains(tx)||!canBuyRitual(p,cost))return false;
        UUID id=p.getUniqueId();
        int old=data.getInt("pacts.count",0);
        boolean first=pactNumber(id)==0;
        if(first){data.set("pacts.players."+id,old+1);data.set("pacts.count",old+1);}
        data.set(tx,id.toString());
        var history=data.getStringList("transactions");
        appendTransaction("RITUAL_SIGN",id,new UUID(0,0),cost);
        if(changeBalanceSaved(id,-cost))return true;
        if(first){data.set("pacts.players."+id,null);data.set("pacts.count",old);}
        data.set(tx,null);
        data.set("transactions",history);
        return false;
    }
    private LarryTravel travel;
    LarryTravel travel(){return travel;}
    private LarryLobby voidLobby;
    private File dataFile;
    static boolean lobbyTabAllowed(String name){return Set.of("register","login","smp","helps","ram","mute","unmute","banip","listban","ac","modo","tp").contains(name);}
    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST)
    public void filterLobbyCommands(org.bukkit.event.player.PlayerCommandSendEvent event){
        if(!getConfig().getBoolean("network.auth-only",false))return;
        Set<String> hidden=new java.util.HashSet<>();
        for(String name:getDescription().getCommands().keySet()){
            if(lobbyTabAllowed(name))continue;
            var cmd=getCommand(name);if(cmd==null)continue;
            hidden.add(name);hidden.addAll(cmd.getAliases());
        }
        String namespace=getName().toLowerCase(Locale.ROOT)+":";
        event.getCommands().removeIf(name->hidden.contains(name)||name.startsWith(namespace)&&hidden.contains(name.substring(namespace.length())));
    }
    private final Map<UUID,String> cachedTags=new java.util.HashMap<>();
    private final Map<UUID,String> cachedHeaders=new java.util.HashMap<>();
    private long displayMtime=Long.MIN_VALUE,displaySize=-1;
    private FileConfiguration cachedDisplay;
    private final DecimalFormat money = new DecimalFormat("#,##0.0000", DecimalFormatSymbols.getInstance(Locale.CANADA_FRENCH));

    private void watchNetworkStop(){
        var signal=java.nio.file.Path.of(".larry-stop-"+ProcessHandle.current().pid());
        try {java.nio.file.Files.deleteIfExists(signal);}catch(java.io.IOException failure){return;}
        getServer().getScheduler().runTaskTimer(this,()->{
            try{if(java.nio.file.Files.deleteIfExists(signal))getServer().shutdown();}
            catch(java.io.IOException ignored){}
        },20L,20L);
    }
    public void onEnable() {
        watchNetworkStop();
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().severe("Impossible de créer le dossier de données.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        dataFile = new File(getDataFolder(), "data.yml");
        try {
            File featuresFile=new File(getDataFolder(),"features.yml");
            Path initialized=getDataFolder().toPath().resolve("data-initialized");
            LarryPersistence.snapshot(this);
            if (Files.exists(initialized) || dataFile.exists() != featuresFile.exists()) {
                if (!dataFile.isFile() || !featuresFile.isFile()) throw new IOException("data.yml ou features.yml manquant");
            }
            data=new YamlConfiguration();if(dataFile.exists())data.load(dataFile);
            if(featuresFile.exists())new YamlConfiguration().load(featuresFile);
            migrateMoneyUnits();
        }catch(Exception ex){data=null;getLogger().severe("Données illisibles : arrêt de sécurité, aucun fichier écrasé. "+ex.getMessage());getServer().shutdown();getServer().getPluginManager().disablePlugin(this);return;}
        for (String name : getDescription().getCommands().keySet()) {
            if (getCommand(name) != null) {
                getCommand(name).setExecutor(this);
                getCommand(name).setTabCompleter(this);
            }
        }
        getServer().getPluginManager().registerEvents(this, this);
        // Désactive la barre de localisation des joueurs dans tous les mondes chargés.
        Bukkit.getWorlds().forEach(this::disablePlayerLocatorBar);
        getConfig().addDefault("economy.sale-tax-percent",5.0);
        new LarryModeration(this);
        new RamCommand(this);
        travel=new LarryTravel(this);
        if(!getConfig().getBoolean("network.auth-only",false))smpSpawn=new LarrySmpSpawn(this);
        if(getConfig().getBoolean("network.auth-only",false))voidLobby=new LarryLobby(this);
        auth = new LarpersAuth(this);
        if(smpSpawn!=null)getServer().getPluginManager().registerEvents(new OwnerMobs(this),this);
        features = new LarpersFeatures(this);
        try {
            if (!dataFile.isFile() || !new File(getDataFolder(),"features.yml").isFile()) throw new IOException("Initialisation des fichiers incomplète");
            Path initialized=getDataFolder().toPath().resolve("data-initialized");
            if (Files.notExists(initialized)) Files.createFile(initialized);
        } catch (IOException ex) {
            getLogger().severe("Initialisation des données impossible : "+ex.getMessage());
            getServer().shutdown();
            return;
        }
        antiCheat = new LarpersAntiCheat(this);
        // Install the shared contextual completer after all command executors are registered.
        for(String name:getDescription().getCommands().keySet()){
            if(getCommand(name)!=null&&!Set.of("ram","mute","unmute","banip","listban").contains(name))getCommand(name).setTabCompleter(features);
        }
        webDashboard = new LarpersWebDashboard(this, this);
        long lotteryEnd=data.getLong("lottery.ends-at",0L);
        if(data.getBoolean("lottery.active",false)) {
            long remaining=Math.max(1L,lotteryEnd-System.currentTimeMillis());
            lotteryTimer=getServer().getScheduler().runTaskLater(this,()->finishLottery(true),Math.max(1L,remaining/50L));
        }
        getServer().getScheduler().runTaskTimer(this,this::updatePlayerTags,1L,20L);
        getServer().getScheduler().runTaskLater(this, () -> {
            if(smpSpawn!=null)smpSpawn.initialize();
            if(voidLobby!=null)voidLobby.initialize();
        }, 1L);
        getLogger().info("Larry SMP "+getDescription().getVersion()+" actif. Aucun claim ni protection de parcelle n'est enregistré.");
    }

    void routeNewPlayerToSpawn(Player player){if(smpSpawn!=null)smpSpawn.firstArrival(player);}

    // Protection du spawn uniquement, sans claims ni restriction des bases.
    public boolean protectedSpawn(org.bukkit.Location location) {
        if(ritualZone!=null&&ritualZone.test(location))return true;
        if (!getConfig().getBoolean("security.spawn.enabled", true)
                || getConfig().getBoolean("network.auth-only", false)
                || location.getWorld() == null
                || !location.getWorld().getName().equals(getConfig().getString("security.spawn.world", "world"))) return false;
        int radius = Math.max(0, Math.min(256, getConfig().getInt("security.spawn.radius", 32)));
        if (radius == 0) return false;
        org.bukkit.Location spawn = location.getWorld().getSpawnLocation();
        return Math.abs((long)location.getBlockX()-spawn.getBlockX()) <= radius
                && Math.abs((long)location.getBlockZ()-spawn.getBlockZ()) <= radius;
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnBreak(org.bukkit.event.block.BlockBreakEvent event) {
        if (protectedSpawn(event.getBlock().getLocation()) && !isLpcAdmin(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnPlace(org.bukkit.event.block.BlockPlaceEvent event) {
        if (protectedSpawn(event.getBlock().getLocation()) && !isLpcAdmin(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnExplosion(org.bukkit.event.entity.EntityExplodeEvent event) {
        event.blockList().removeIf(block -> protectedSpawn(block.getLocation()));
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnBlockExplosion(org.bukkit.event.block.BlockExplodeEvent event) {
        event.blockList().removeIf(block -> protectedSpawn(block.getLocation()));
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnPvp(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        var attacker = event.getDamager();
        if (!(attacker instanceof Player) && !(attacker instanceof Projectile projectile && projectile.getShooter() instanceof Player)) return;
        if (protectedSpawn(victim.getLocation()) || protectedSpawn(attacker.getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnPistonExtend(org.bukkit.event.block.BlockPistonExtendEvent event) {
        if (protectedSpawn(event.getBlock().getLocation()) || event.getBlocks().stream().anyMatch(block ->
                protectedSpawn(block.getLocation()) || protectedSpawn(block.getRelative(event.getDirection()).getLocation()))) event.setCancelled(true);
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnPistonRetract(org.bukkit.event.block.BlockPistonRetractEvent event) {
        if (protectedSpawn(event.getBlock().getLocation()) || event.getBlocks().stream().anyMatch(block ->
                protectedSpawn(block.getLocation()) || protectedSpawn(block.getRelative(event.getDirection().getOppositeFace()).getLocation())
                || protectedSpawn(block.getRelative(event.getDirection()).getLocation()))) event.setCancelled(true);
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnFlow(org.bukkit.event.block.BlockFromToEvent event) {
        if (protectedSpawn(event.getToBlock().getLocation()) && !protectedSpawn(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnBucketEmpty(org.bukkit.event.player.PlayerBucketEmptyEvent event) {
        if (protectedSpawn(event.getBlockClicked().getLocation()) || protectedSpawn(event.getBlockClicked().getRelative(event.getBlockFace()).getLocation())) {
            if (!isLpcAdmin(event.getPlayer())) event.setCancelled(true);
        }
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled=true)
    public void protectSpawnBucketFill(org.bukkit.event.player.PlayerBucketFillEvent event) {
        if (protectedSpawn(event.getBlockClicked().getLocation()) && !isLpcAdmin(event.getPlayer())) event.setCancelled(true);
    }

    private void disablePlayerLocatorBar(org.bukkit.World world) {
        try {
            world.setGameRule(org.bukkit.GameRule.LOCATOR_BAR, false);
        } catch (IllegalArgumentException ex) {
            getLogger().warning("Impossible de désactiver locator_bar dans " + world.getName() + ": " + ex.getMessage());
        }
    }

    @EventHandler
    public void onWorldLoad(org.bukkit.event.world.WorldLoadEvent event) {
        disablePlayerLocatorBar(event.getWorld());
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLobbyPvp(EntityDamageByEntityEvent event) {
        if (!getConfig().getBoolean("network.auth-only", false)) return;
        if (!(event.getEntity() instanceof Player)) return;
        org.bukkit.entity.Entity damager = event.getDamager();
        boolean playerAttack = damager instanceof Player
                || (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player);
        if (playerAttack) event.setCancelled(true);
    }

    @Override
    public void onDisable() {
        ritualZone=null;
        if(travel!=null)travel.shutdown();
        if (features != null) features.shutdown();
        if (antiCheat != null) antiCheat.shutdown();
        if (webDashboard != null) webDashboard.shutdown();
        if(data!=null&&!saveData())getLogger().severe("Sauvegarde finale impossible : vérifier le disque avant mise à jour.");
    }

    boolean saveData() {
        if(dataFile==null||data==null)return false;
        Path target=dataFile.toPath();
        Path temporary=target.resolveSibling(target.getFileName()+".tmp");
        try {
            byte[] bytes=data.saveToString().getBytes(StandardCharsets.UTF_8);
            try(FileChannel channel=FileChannel.open(temporary,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE)) {
                ByteBuffer buffer=ByteBuffer.wrap(bytes);
                while(buffer.hasRemaining())channel.write(buffer);
                channel.force(true);
            }
            try { Files.move(temporary,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch(AtomicMoveNotSupportedException ex) { Files.move(temporary,target,StandardCopyOption.REPLACE_EXISTING); }
            return true;
        } catch(IOException ex) {
            getLogger().severe("Échec de sauvegarde atomique de data.yml: "+ex.getMessage());
            try { Files.deleteIfExists(temporary); } catch(IOException ignored) { }
            return false;
        }
    }

    // Keep legacy decimal mirrors for existing readers; integer units are authoritative.
    private double ledgerAmount(String path,double fallback){
        Object stored=data.get("money-units."+path);
        if(stored!=null){
            if(!(stored instanceof Integer||stored instanceof Long))throw new IllegalStateException("Unités invalides: "+path);
            long units=((Number)stored).longValue();
            if(units<0||units>AntiDuplication.MAX_UNITS)throw new IllegalStateException("Unités hors limites: "+path);
            return AntiDuplication.amount(units);
        }
        Object raw=data.get(path);
        if(raw!=null&&!(raw instanceof Number))throw new IllegalStateException("Montant invalide: "+path);
        long units=AntiDuplication.units(raw==null?fallback:((Number)raw).doubleValue());
        if(units<0)throw new IllegalStateException("Montant négatif: "+path);
        return AntiDuplication.amount(units);
    }
    private void setLedgerAmount(String path,double amount){
        long units=AntiDuplication.units(amount);
        if(units<0)throw new IllegalArgumentException("Montant négatif: "+path);
        data.set("money-units."+path,units);data.set(path,AntiDuplication.amount(units));
    }
    private void migrateMoneyUnits()throws IOException{
        if(data.getBoolean("money-units-v1"))return;
        if(dataFile.exists()){
            Path source=dataFile.toPath(),backup=source.resolveSibling("data.yml.pre-units.bak");
            if(!Files.exists(backup))Files.copy(source,backup);
        }
        for(String group:List.of("balances","bounties","clan-banks")){
            var section=data.getConfigurationSection(group);if(section==null)continue;
            for(String name:new ArrayList<>(section.getKeys(false))){
                String path=group+"."+name;setLedgerAmount(path,ledgerAmount(path,0));
            }
        }
        setLedgerAmount("lottery.pot",ledgerAmount("lottery.pot",0));
        data.set("money-units-v1",true);
        if(!saveData())throw new IOException("Migration monétaire non sauvegardée");
    }

    private String key(UUID uuid) {
        return uuid.toString();
    }

    double balance(UUID uuid) {
        return ledgerAmount("balances."+key(uuid),0);
    }

    public double bountyAmount(UUID uuid) {
        return ledgerAmount("bounties."+key(uuid),0);
    }

    public java.util.Map<UUID,Double> bountyLeaderboard() {
        java.util.Map<UUID,Double> result=new java.util.HashMap<>();
        var section=data.getConfigurationSection("bounties");
        if(section==null)return result;
        for(String raw:section.getKeys(false)) {
            try {
                UUID uuid=UUID.fromString(raw);
                double value=bountyAmount(uuid);
                if(value>0.0)result.put(uuid,value);
            } catch(IllegalArgumentException ignored) { }
        }
        return result;
    }

    private void setBalance(UUID uuid, double amount) {
        if (!Double.isFinite(amount)) return;
        setLedgerAmount("balances." + key(uuid), Math.max(0.0, amount));
        saveData();
    }

    boolean debit(UUID uuid, double amount) {
        if (!Double.isFinite(amount) || amount <= 0.0 || balance(uuid) < amount) return false;
        try{setLedgerAmount("balances."+key(uuid),AntiDuplication.add(balance(uuid),-amount));}catch(ArithmeticException|IllegalArgumentException ex){return false;}
        return true;
    }

    void credit(UUID uuid, double amount) {
        if (!Double.isFinite(amount) || amount <= 0.0) return;
        double next;try{next=AntiDuplication.add(balance(uuid),amount);}catch(ArithmeticException|IllegalArgumentException ex){getLogger().warning("Crédit hors limites: "+uuid);return;}
        if (!Double.isFinite(next)) {
            getLogger().warning("Crédit refusé: dépassement numérique pour " + uuid);
            return;
        }
        setLedgerAmount("balances." + key(uuid), next);
    }
    double clanBank(String bankId,double legacy){
        return ledgerAmount("clan-banks."+bankId,legacy);
    }
    boolean changeClanBank(String bankId,double legacy,UUID player,double amount,boolean deposit){
        if(!Double.isFinite(amount)||amount<=0)return false;
        String bankPath="clan-banks."+bankId,playerPath="balances."+key(player);
        double oldBank=clanBank(bankId,legacy),oldBalance=balance(player);
        if(deposit?oldBalance<amount:oldBank<amount)return false;
        double nextBank,nextBalance;try{nextBank=AntiDuplication.add(oldBank,deposit?amount:-amount);nextBalance=AntiDuplication.add(oldBalance,deposit?-amount:amount);}catch(ArithmeticException|IllegalArgumentException ex){return false;}
        if(!Double.isFinite(nextBank)||!Double.isFinite(nextBalance))return false;
        Object oldStored=data.get(bankPath);var history=data.getStringList("transactions");
        setLedgerAmount(bankPath,nextBank);setLedgerAmount(playerPath,nextBalance);
        UUID system=new UUID(0L,0L);
        appendTransaction(deposit?"CLAN_DEPOSIT":"CLAN_WITHDRAW",deposit?player:system,deposit?system:player,amount);
        if(saveData())return true;
        if(oldStored==null){data.set(bankPath,null);data.set("money-units."+bankPath,null);}else setLedgerAmount(bankPath,oldBank);setLedgerAmount(playerPath,oldBalance);data.set("transactions",history);return false;
    }
    boolean changeBalanceSaved(UUID player,double delta){
        double previous=balance(player),next;try{next=AntiDuplication.add(previous,delta);}catch(ArithmeticException|IllegalArgumentException ex){return false;}
        if(!Double.isFinite(delta)||!Double.isFinite(next)||next<0)return false;
        setLedgerAmount("balances."+key(player),next);
        if(saveData())return true;
        setLedgerAmount("balances."+key(player),previous);return false;
    }
    boolean hasQuestClaim(String claim){return data.getBoolean("quest-claims."+claim,false);}
    boolean commitQuestClaim(UUID player,String claim,double reward,boolean weekly){
        if(hasQuestClaim(claim)||!Double.isFinite(reward)||reward<=0)return false;
        double before=balance(player),after;try{after=AntiDuplication.add(before,reward);}catch(ArithmeticException|IllegalArgumentException ex){return false;}
        var history=data.getStringList("transactions");
        setLedgerAmount("balances."+key(player),after);data.set("quest-claims."+claim,true);
        appendTransaction(weekly?"QUEST_WEEKLY":"QUEST_DAILY",new UUID(0L,0L),player,reward);
        if(saveData())return true;
        setLedgerAmount("balances."+key(player),before);data.set("quest-claims."+claim,null);data.set("transactions",history);return false;
    }
    boolean rewardClaimed(String claim){return data.getBoolean("reward-claims."+claim);}
    boolean commitReward(UUID player,String claim,double reward,String type){
        if(rewardClaimed(claim)||reward<=0)return false;
        double before=balance(player),after;try{after=AntiDuplication.add(before,reward);}catch(ArithmeticException|IllegalArgumentException ex){return false;}
        var history=data.getStringList("transactions");
        setLedgerAmount("balances."+key(player),after);data.set("reward-claims."+claim,true);
        appendTransaction(type,new UUID(0L,0L),player,reward);
        if(saveData())return true;
        setLedgerAmount("balances."+key(player),before);data.set("reward-claims."+claim,null);data.set("transactions",history);return false;
    }
    boolean initChest(String id,List<ItemStack> legacy,int level){
        String path="clan-chests."+id;
        if(data.contains(path))return true;
        data.set(path+".items",legacy);data.set(path+".level",level);
        if(saveData())return true;data.set(path,null);return false;
    }
    int chestLevel(String id,int legacy){return Math.max(1,Math.min(7,data.getInt("clan-chests."+id+".level",legacy)));}
    ItemStack[] chestItems(String id){
        var list=data.getList("clan-chests."+id+".items");
        if(list==null||list.size()!=54)throw new IllegalStateException("Coffre incomplet");
        ItemStack[] result=new ItemStack[54];
        for(int i=0;i<54;i++){Object v=list.get(i);if(v!=null&&!(v instanceof ItemStack))throw new IllegalStateException("Objet de coffre invalide");result[i]=v==null?null:((ItemStack)v).clone();}
        return result;
    }
    boolean commitChest(String tx,UUID player,String id,ItemStack[] expected,ItemStack[] after){
        if(commerceCommitted(tx)||!java.util.Arrays.equals(chestItems(id),expected)||after.length!=54)return false;
        String path="clan-chests."+id+".items";
        data.set(path,java.util.Arrays.asList(after));data.set("commerce-commits."+tx,true);data.set("pending-participants."+tx,List.of(player.toString()));
        if(saveData())return true;
        data.set(path,java.util.Arrays.asList(expected));data.set("commerce-commits."+tx,null);data.set("pending-participants."+tx,null);return false;
    }
    boolean upgradeChest(String id,UUID player,int level,double cost){
        String path="clan-chests."+id+".level";
        if(!data.contains(path)||chestLevel(id,1)!=level||level>=7)return false;
        double before=balance(player),after;try{after=AntiDuplication.add(before,-cost);}catch(ArithmeticException|IllegalArgumentException ex){return false;}
        var history=data.getStringList("transactions");data.set(path,level+1);setLedgerAmount("balances."+key(player),after);
        appendTransaction("CLAN_CHEST_UPGRADE",player,new UUID(0L,0L),cost);
        if(saveData())return true;
        data.set(path,level);setLedgerAmount("balances."+key(player),before);data.set("transactions",history);return false;
    }
    boolean commitTradeMoney(UUID first,UUID second,double firstPays,double secondPays,String tradeId) {
        double a=balance(first),b=balance(second);
        if(first.equals(second)||hasTradeCommit(tradeId)||!Double.isFinite(firstPays)||!Double.isFinite(secondPays)||firstPays<0||secondPays<0||a<firstPays||b<secondPays)return false;
        double nextA,nextB;try{nextA=AntiDuplication.add(AntiDuplication.add(a,-firstPays),secondPays);nextB=AntiDuplication.add(AntiDuplication.add(b,-secondPays),firstPays);}catch(ArithmeticException|IllegalArgumentException ex){return false;}
        if(!Double.isFinite(nextA)||!Double.isFinite(nextB))return false;
        var history=data.getStringList("transactions");
        setLedgerAmount("balances."+key(first),nextA);
        setLedgerAmount("balances."+key(second),nextB);
        appendTransaction("TRADE",first,second,firstPays);
        appendTransaction("TRADE",second,first,secondPays);
        data.set("trade-commits."+tradeId,true);data.set("pending-participants."+tradeId,List.of(first.toString(),second.toString()));
        if(saveData())return true;
        setLedgerAmount("balances."+key(first),a);setLedgerAmount("balances."+key(second),b);
        data.set("transactions",history);data.set("trade-commits."+tradeId,null);data.set("pending-participants."+tradeId,null);
        return false;
    }
    boolean migrateAuctions(org.bukkit.configuration.ConfigurationSection legacy){
        if(data.getBoolean("auction-migrated"))return true;
        if(legacy!=null)for(String id:legacy.getKeys(false)){
            var entry=legacy.getConfigurationSection(id);
            if(entry!=null)data.createSection("auctions."+id,entry.getValues(true));
        }
        data.set("auction-migrated",true);
        if(saveData())return true;
        data.set("auction-migrated",null);data.set("auctions",null);return false;
    }
    org.bukkit.configuration.ConfigurationSection auctions(){return data.getConfigurationSection("auctions");}
    org.bukkit.configuration.ConfigurationSection auctionEntry(String id){return data.getConfigurationSection("auctions."+id);}
    boolean commerceCommitted(String id){return data.getBoolean("commerce-commits."+id);}
    boolean clearCommerceCommit(String id){return clearPending("commerce-commits",id);}
    long lastShopPurchase(String key){return data.getLong("market-last-purchase."+key,0L);}
    boolean commitCommerce(String tx,UUID player,double delta,UUID seller,double sellerCredit,String auctionId,Map<String,Object> listing,boolean remove,String type){
        return commitCommerce(tx,player,delta,seller,sellerCredit,auctionId,listing,remove,type,null);
    }
    boolean commitCommerce(String tx,UUID player,double delta,UUID seller,double sellerCredit,String auctionId,Map<String,Object> listing,boolean remove,String type,String purchasedKey){
        return commitCommerce(tx,player,delta,seller,sellerCredit,auctionId,listing,remove,type,purchasedKey,Map.of());
    }

    long committedSaleQuantity(String item) {
        return data.getLong("market-sold."+item);
    }

    boolean commitCommerce(String tx,UUID player,double delta,UUID seller,double sellerCredit,String auctionId,Map<String,Object> listing,boolean remove,String type,String purchasedKey,Map<String,Long> sold){
        var previousSales=new java.util.HashMap<String,Object>();
        var nextSales=new java.util.HashMap<String,Long>();
        for(var entry:sold.entrySet()){
            String item=entry.getKey();
            if(!item.matches("[a-z0-9_]+")||entry.getValue()<=0)return false;
            String salePath="market-sold."+item;
            previousSales.put(salePath,data.get(salePath));
            try { nextSales.put(salePath,Math.addExact(committedSaleQuantity(item),entry.getValue())); }
            catch(ArithmeticException ex){return false;}
        }
        if(purchasedKey!=null&&(!"SHOP_BUY".equals(type)||delta>=0||!purchasedKey.matches("[a-z0-9_]+")))return false;
        String purchasePath=purchasedKey==null?null:"market-last-purchase."+purchasedKey;
        Object previousPurchase=purchasePath==null?null:data.get(purchasePath);
        if(commerceCommitted(tx)||!Double.isFinite(delta)||!Double.isFinite(sellerCredit)||sellerCredit<0)return false;
        double before=balance(player),after,oldSeller=seller==null?0:balance(seller),newSeller;
        try{after=AntiDuplication.add(before,delta);newSeller=AntiDuplication.add(oldSeller,sellerCredit);}catch(ArithmeticException|IllegalArgumentException ex){return false;}
        if(!Double.isFinite(after)||after<0||!Double.isFinite(newSeller)||player.equals(seller))return false;
        String path=auctionId==null?null:"auctions."+auctionId;
        var oldEntry=path==null?null:data.getConfigurationSection(path);
        if(path!=null&&(remove?oldEntry==null:oldEntry!=null))return false;
        Map<String,Object> oldListing=oldEntry==null?null:new java.util.LinkedHashMap<>(oldEntry.getValues(false));
        var history=data.getStringList("transactions");
        setLedgerAmount("balances."+key(player),after);
        if(seller!=null)setLedgerAmount("balances."+key(seller),newSeller);
        if(path!=null){data.set(path,null);if(!remove)data.createSection(path,listing);}
        UUID system=new UUID(0L,0L);
        if(delta!=0)appendTransaction(type,delta<0?player:system,delta<0?(seller==null?system:seller):player,Math.abs(delta));
        data.set("commerce-commits."+tx,true);data.set("pending-participants."+tx,List.of(player.toString()));
        if(purchasePath!=null)data.set(purchasePath,System.currentTimeMillis());
        nextSales.forEach(data::set);
        if(saveData())return true;
        previousSales.forEach(data::set);
        if(purchasePath!=null)data.set(purchasePath,previousPurchase);
        setLedgerAmount("balances."+key(player),before);
        if(seller!=null)setLedgerAmount("balances."+key(seller),oldSeller);
        if(path!=null){data.set(path,null);if(oldListing!=null)data.createSection(path,oldListing);}
        data.set("transactions",history);data.set("commerce-commits."+tx,null);data.set("pending-participants."+tx,null);return false;
    }
    boolean hasTradeCommit(String tradeId){return data.getBoolean("trade-commits."+tradeId,false);}
    boolean clearTradeCommit(String tradeId){return clearPending("trade-commits",tradeId);}
    private boolean clearPending(String group,String id){
        String path=group+"."+id,participants="pending-participants."+id;
        Object before=data.get(path),owners=data.get(participants);
        data.set(path,null);data.set(participants,null);
        if(saveData())return true;
        data.set(path,before);data.set(participants,owners);return false;
    }
    Set<String> pendingIds(boolean trade){var section=data.getConfigurationSection(trade?"trade-commits":"commerce-commits");return section==null?Set.of():new java.util.HashSet<>(section.getKeys(false));}
    List<String> pendingParticipants(String tx){return data.getStringList("pending-participants."+tx);}
    boolean hasPending(UUID player){var section=data.getConfigurationSection("pending-participants");if(section==null)return false;return section.getKeys(false).stream().anyMatch(tx->pendingParticipants(tx).contains(player.toString()));}
    boolean recoverAuthenticated(Player player){return features==null||features.recoverAuthenticated(player);}
    boolean authenticatedPlayer(Player player){return player!=null&&player.isOnline()&&auth!=null&&auth.isAuthenticated(player)&&!hasPending(player.getUniqueId());}
    void recordTransaction(String type, UUID from, UUID to, double amount) {
        appendTransaction(type,from,to,amount);saveData();
    }
    private void appendTransaction(String type, UUID from, UUID to, double amount) {
        if (!Double.isFinite(amount) || amount <= 0.0) return;
        List<String> records = data.getStringList("transactions");
        records.add(System.currentTimeMillis() + "|" + type + "|" + from + "|" + to + "|" + amount);
        if (records.size() > 2000) records = new ArrayList<>(records.subList(records.size() - 2000, records.size()));
        data.set("transactions", records);
    }

    private void reply(CommandSender sender, String message) {
        sender.sendMessage(ChatColor.GOLD + "[Larry] " + ChatColor.RESET + message);
    }

    private String format(double amount) {
        return money.format(amount) + " Larry";
    }

    private boolean isStaff(CommandSender sender) {
        return sender.isOp() || sender.hasPermission("larpers.staff") || sender.hasPermission("larpers.admin");
    }

    private Player requirePlayer(CommandSender sender) {
        if (sender instanceof Player player) return player;
        reply(sender, "Cette commande doit être utilisée en jeu.");
        return null;
    }

    private Double parseAmount(String raw) {
        try {
            double value = Double.parseDouble(raw.replace(',', '.'));
            return Double.isFinite(value) && value >=0.0001 && java.math.BigDecimal.valueOf(value).stripTrailingZeros().scale()<=4 && AntiDuplication.units(value)>0 ? value : null;
        } catch (IllegalArgumentException|ArithmeticException ex) {
            return null;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if(sender instanceof Player p&&!name.equals("login")&&!name.equals("register")&&!authenticatedPlayer(p)){reply(sender,"Authentification ou récupération requise.");return true;}
        if (getConfig().getBoolean("network.auth-only", false) && !name.equals("register") && !name.equals("login") && !name.equals("smp")) {
            reply(sender, "Le lobby sert uniquement à l’authentification. Connecte-toi pour rejoindre le SMP.");
            return true;
        }
        try {
            switch (name) {
                case "smp" -> {
                    Player player=requirePlayer(sender);
                    if(player!=null){if(args.length!=0)reply(sender,"Usage : /smp");else auth.requestSmp(player);}
                    return true;
                }
                case "spawn" -> {
                    Player player=requirePlayer(sender);
                    if(player!=null){
                        if(args.length!=0)reply(sender,"Usage : /spawn");
                        else if(travel.blocked(player))return true;
                        else if(smpSpawn==null)reply(sender,"Spawn vanilla indisponible.");
                        else smpSpawn.command(player);
                    }
                    return true;
                }
                case "setspawn" -> {
                    if(!isLpcAdminSender(sender)){reply(sender,"Permission insuffisante.");return true;}
                    Player player=requirePlayer(sender);
                    if(player!=null){
                        if(args.length>1||args.length==1&&!args[0].equalsIgnoreCase("east"))reply(sender,"Usage : /setspawn [east]");
                        else if(smpSpawn==null)reply(sender,"Village désactivé.");
                        else smpSpawn.setSpawn(player,args.length==1);
                    }
                    return true;
                }
                case "bed" -> {
                    Player player=requirePlayer(sender);
                    if(player!=null){if(args.length!=0)reply(sender,"Usage : /bed");else travel.bed(player);}
                    return true;
                }
                case "register", "login" -> {
                    Player player = requirePlayer(sender);
                    if (player != null) auth.command(player, name, args);
                    return true;
                }
                case "invsee" -> {
                    if (!isStaff(sender)) {
                        reply(sender, "Permission insuffisante.");
                        return true;
                    }
                    Player viewer = requirePlayer(sender);
                    if (viewer == null) return true;
                    if (args.length != 1) {
                        reply(sender, "Usage : /invsee <joueur>");
                        return true;
                    }
                    Player target = Bukkit.getPlayerExact(args[0]);
                    if (target == null) {
                        reply(sender, "Ce joueur doit être connecté.");
                        return true;
                    }
                    openInvsee(viewer, target);
                    return true;
                }
                case "balance" -> {
                    if (args.length == 0) {
                        Player player = requirePlayer(sender);
                        if (player == null) return true;
                        reply(sender, "Ton solde : " + format(balance(player.getUniqueId())));
                    } else {
                        if (!isStaff(sender)) {
                            reply(sender, "Permission insuffisante.");
                            return true;
                        }
                        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
                        reply(sender, "Solde de " + args[0] + " : " + format(balance(target.getUniqueId())));
                    }
                    return true;
                }
                case "pay" -> {
                    Player player = requirePlayer(sender);
                    if (player == null) return true;
                    if (args.length != 2) {
                        reply(sender, "Usage : /pay <joueur> <montant>");
                        return true;
                    }
                    Player target = Bukkit.getPlayerExact(args[0]);
                    Double amount = parseAmount(args[1]);
                    if (target == null || target.equals(player) || amount == null) {
                        reply(sender, "Joueur en ligne ou montant invalide.");
                        return true;
                    }
                    if (!Double.isFinite(balance(target.getUniqueId()) + amount)) {
                        reply(sender, "Le solde du destinataire dépasserait la limite numérique.");
                        return true;
                    }
                    double beforeSender=balance(player.getUniqueId()),beforeTarget=balance(target.getUniqueId());
                    List<String> beforeRecords=data.getStringList("transactions");
                    if (!debit(player.getUniqueId(), amount)) {
                        reply(sender, "Fonds insuffisants.");
                        return true;
                    }
                    double receiverNext;try{receiverNext=AntiDuplication.add(beforeTarget,amount);}catch(ArithmeticException|IllegalArgumentException ex){setLedgerAmount("balances."+key(player.getUniqueId()),beforeSender);reply(sender,"Solde du destinataire hors limites.");return true;}
                    setLedgerAmount("balances."+key(target.getUniqueId()),receiverNext);
                    appendTransaction("PAY",player.getUniqueId(),target.getUniqueId(),amount);
                    if(!saveData()){
                        setLedgerAmount("balances."+key(player.getUniqueId()),beforeSender);
                        setLedgerAmount("balances."+key(target.getUniqueId()),beforeTarget);
                        data.set("transactions",beforeRecords);
                        reply(sender,"Paiement annulé : sauvegarde impossible.");return true;
                    }
                    reply(player, "Tu as envoyé " + format(amount) + " à " + target.getName() + ".");
                    reply(target, "Tu as reçu " + format(amount) + " de " + player.getName() + ".");
                    return true;
                }
                case "history" -> {
                    if(args.length>1){reply(sender,"Usage : /history [joueur]");return true;}
                    UUID targetId;
                    String targetName;
                    if (args.length == 0) {
                        Player player = requirePlayer(sender);
                        if (player == null) return true;
                        targetId = player.getUniqueId();
                        targetName = player.getName();
                    } else {
                        if (!isStaff(sender)) { reply(sender, "Permission insuffisante."); return true; }
                        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
                        targetId = target.getUniqueId();
                        targetName = args[0];
                    }
                    List<String> records = data.getStringList("transactions");
                    int shown = 0;
                    reply(sender, "Historique Larry de " + targetName + " (10 dernières opérations) :");
                    for (int i = records.size() - 1; i >= 0 && shown < 10; i--) {
                        String[] parts = records.get(i).split("\\|");
                        if (parts.length != 5) continue;
                        if (!parts[2].equals(targetId.toString()) && !parts[3].equals(targetId.toString())) continue;
                        long stamp;
                        try { stamp = Long.parseLong(parts[0]); } catch (NumberFormatException ex) { continue; }
                        String direction = parts[2].equals(targetId.toString()) ? "-" : "+";
                        String date = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new java.util.Date(stamp));
                        reply(sender, date + " " + parts[1] + " " + direction + parts[4] + " Larry");
                        shown++;
                    }
                    if (shown == 0) reply(sender, "Aucune transaction enregistrée.");
                    return true;
                }
                case "baltop" -> {
                    var section = data.getConfigurationSection("balances");
                    if (section == null || section.getKeys(false).isEmpty()) {
                        reply(sender, "Aucun solde enregistré.");
                        return true;
                    }
                    List<String> ids = new ArrayList<>(section.getKeys(false));
                    ids.removeIf(id->{try{return balance(UUID.fromString(id))<=0;}catch(IllegalArgumentException ex){return true;}});
                    ids.sort(Comparator.comparingDouble((String id) -> balance(UUID.fromString(id))).reversed());
                    reply(sender, "§6--- Classement des fortunes Larry ---");
                    int rank = 1;
                    for (String id : ids) {
                        if (rank > 10) break;
                        OfflinePlayer offline = Bukkit.getOfflinePlayer(UUID.fromString(id));
                        String playerName = offline.getName() == null ? id.substring(0, 8) : offline.getName();
                        reply(sender, rank + ". " + playerName + " : " + format(balance(UUID.fromString(id))));
                        rank++;
                    }
                    return true;
                }
                case "bounty" -> {
                    if (args.length == 0 || args.length == 1 && args[0].equalsIgnoreCase("list")) {
                        features.openBountyMenu(sender);
                        return true;
                    }
                    Player player = requirePlayer(sender);
                    if (player == null) return true;
                    if (args.length != 2) {
                        reply(sender, "Usage : /bounty <joueur> <montant>");
                        return true;
                    }
                    Player target = Bukkit.getPlayerExact(args[0]);
                    Double amount = parseAmount(args[1]);
                    if (target == null || target.equals(player) || amount == null) {
                        reply(sender, "Cible ou montant invalide.");
                        return true;
                    }
                    String targetId = key(target.getUniqueId());
                    double previousBounty=bountyAmount(target.getUniqueId()), previousBalance=balance(player.getUniqueId());
                    var previousHistory=data.getStringList("transactions");
                    double nextBounty;try{nextBounty=AntiDuplication.add(previousBounty,amount);}catch(ArithmeticException|IllegalArgumentException ex){reply(sender,"Prime hors limites.");return true;}
                    if (!Double.isFinite(nextBounty)) {
                        reply(sender, "La prime totale dépasserait la limite numérique.");
                        return true;
                    }
                    if (!debit(player.getUniqueId(), amount)) {
                        reply(sender, "Fonds insuffisants.");
                        return true;
                    }
                    setLedgerAmount("bounties." + targetId, nextBounty);
                    appendTransaction("BOUNTY_PLACE",player.getUniqueId(),new UUID(0L,0L),amount);
                    if(!saveData()){setLedgerAmount("bounties."+targetId,previousBounty);setLedgerAmount("balances."+key(player.getUniqueId()),previousBalance);data.set("transactions",previousHistory);reply(sender,"Prime annulée : sauvegarde impossible.");return true;}
                    Bukkit.broadcastMessage(ChatColor.GOLD + "[Larry] " + player.getName() + " ajoute " + format(amount) + " à la prime de " + target.getName() + " ! Prime totale : " + format(nextBounty) + ".");
                    return true;
                }
                case "eco" -> {
                    if (!sender.hasPermission("larpers.admin")) {
                        reply(sender, "Permission insuffisante.");
                        return true;
                    }
                    if (args.length != 3) {
                        reply(sender, "Usage : /eco <give|take|set> <joueur> <montant>");
                        return true;
                    }
                    OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[1]);
                    if(target==null||(!target.hasPlayedBefore()&&!target.isOnline())){reply(sender,"Compte inconnu.");return true;}
                    var previousHistory=data.getStringList("transactions");
                    Double amount = parseAmount(args[2]);
                    if(args[0].equalsIgnoreCase("set") && args[2].matches("0+(?:[.,]0+)?"))amount=0.0;
                    if (amount == null) {
                        reply(sender, "Montant invalide.");
                        return true;
                    }
                    double oldBalance = balance(target.getUniqueId());
                    if (args[0].equalsIgnoreCase("give") && !Double.isFinite(oldBalance + amount)) {
                        reply(sender, "Le solde du joueur dépasserait la limite numérique.");
                        return true;
                    }
                    double recordedAmount = amount;
                    UUID systemAccount = new UUID(0L,0L);
                    switch (args[0].toLowerCase(Locale.ROOT)) {
                        case "give" -> {try{setLedgerAmount("balances."+key(target.getUniqueId()),AntiDuplication.add(oldBalance,amount));}catch(ArithmeticException|IllegalArgumentException ex){reply(sender,"Solde hors limites.");return true;}}
                        case "take" -> {
                            recordedAmount = Math.min(oldBalance, amount);
                            setLedgerAmount("balances." + key(target.getUniqueId()), oldBalance - recordedAmount);
                        }
                        case "set" -> {
                            recordedAmount = Math.abs(amount - oldBalance);
                            setLedgerAmount("balances." + key(target.getUniqueId()), amount);
                        }
                        default -> {
                            reply(sender, "Action invalide : give, take ou set.");
                            return true;
                        }
                    }
                    if (recordedAmount > 0) {
                        String action = args[0].toUpperCase(Locale.ROOT);
                        if (action.equals("TAKE") || action.equals("SET") && amount < oldBalance)
                            appendTransaction("ECO_" + action, target.getUniqueId(), systemAccount, recordedAmount);
                        else appendTransaction("ECO_" + action, systemAccount, target.getUniqueId(), recordedAmount);
                    }
                    if(!saveData()){setLedgerAmount("balances."+key(target.getUniqueId()),oldBalance);data.set("transactions",previousHistory);reply(sender,"Opération annulée : sauvegarde impossible.");return true;}
                    reply(sender, "Solde de " + args[1] + " : " + format(balance(target.getUniqueId())));
                    return true;
                }
                case "lottery" -> {
                    if(args.length==0||args[0].equalsIgnoreCase("menu")||args[0].equalsIgnoreCase("pot")) {
                        Player viewer=requirePlayer(sender);if(viewer!=null)features.openLotteryMenu(viewer);return true;
                    }
                    if(args[0].equalsIgnoreCase("buy")) {
                        Player player=requirePlayer(sender);if(player==null)return true;
                        if(!lotteryActive()||System.currentTimeMillis()>=lotteryEndsAt()){reply(sender,"Aucune loterie ouverte. Attends le prochain tirage.");return true;}
                        int count=args.length>=2?Integer.parseInt(args[1]):1;
                        if(count<1||count>1000){reply(sender,"Choisis entre 1 et 1 000 tickets.");return true;}
                        if(lotteryTicketCount()>100000-count){reply(sender,"Limite totale de tickets atteinte.");return true;}
                        double cost=count*50.0,nextPot;try{nextPot=AntiDuplication.add(lotteryPot(),cost);}catch(ArithmeticException|IllegalArgumentException ex){reply(sender,"Jackpot hors limites.");return true;}
                        if(!Double.isFinite(nextPot)){reply(sender,"Le jackpot dépasserait la limite numérique.");return true;}
                        double beforeBalance=balance(player.getUniqueId()),beforePot=lotteryPot();
                        Map<String,Integer> tickets=lotteryTickets();
                        var beforeTickets=new java.util.LinkedHashMap<>(tickets);
                        List<String> beforeRecords=data.getStringList("transactions");
                        if(!debit(player.getUniqueId(),cost)){reply(sender,"Fonds insuffisants : "+format(cost)+".");return true;}
                        tickets.merge(key(player.getUniqueId()),count,Integer::sum);
                        setLotteryTickets(tickets);setLedgerAmount("lottery.pot",nextPot);
                        appendTransaction("LOTTERY_BUY",player.getUniqueId(),new UUID(0L,0L),cost);
                        if(!saveData()){setLedgerAmount("balances."+key(player.getUniqueId()),beforeBalance);setLedgerAmount("lottery.pot",beforePot);setLotteryTickets(beforeTickets);data.set("transactions",beforeRecords);reply(sender,"Achat annulé : sauvegarde impossible.");return true;}
                        reply(sender,"Tickets achetés : "+count+". Jackpot : "+format(nextPot));
                        Bukkit.broadcastMessage(ChatColor.LIGHT_PURPLE+"[LOTERIE] "+player.getName()+" vient d'acheter "+count+" ticket(s)!");
                        return true;
                    }
                    if(args[0].equalsIgnoreCase("start")) {
                        if(!isLpcAdminSender(sender)){reply(sender,"Seuls les administrateurs peuvent démarrer une loterie.");return true;}
                        int minutes=args.length>=2?Integer.parseInt(args[1]):10;
                        if(minutes<1||minutes>1440){reply(sender,"Durée autorisée : 1 à 1440 minutes.");return true;}
                        if(lotteryActive()){reply(sender,"Une loterie est déjà en cours.");return true;}
                        if(!startLottery(minutes,sender.getName()))reply(sender,"Loterie annulée : sauvegarde impossible.");
                        return true;
                    }
                    if(args[0].equalsIgnoreCase("draw")||args[0].equalsIgnoreCase("stop")) {
                        if(!isLpcAdminSender(sender)){reply(sender,"Seuls les administrateurs peuvent terminer une loterie.");return true;}
                        if (finishLottery(false)) reply(sender,"La loterie a été terminée.");
                        else reply(sender,"Aucun tirage terminé. Vérifie l’état de la loterie et la console.");
                        return true;
                    }
                    reply(sender,"Usage : /lottery [menu] | buy <1-1000> | start [minutes] (admin) | draw (admin)");return true;
                }
                default -> {
                    return false;
                }
            }
        } catch (NumberFormatException ex) {
            reply(sender, "Nombre invalide.");
            return true;
        } catch (RuntimeException ex) {
            getLogger().warning("Erreur commande /" + name + " : " + ex.getMessage());
            reply(sender, "Une erreur est survenue. Consulte la console.");
            return true;
        }
    }

    java.util.List<String> dashboardBots(){return features==null?java.util.List.of():features.displays.summary();}
    java.util.Map<UUID,Double> fortunes(){
        var result=new java.util.HashMap<UUID,Double>();
        var section=data.getConfigurationSection("balances");
        if(section!=null)for(String key:section.getKeys(false))try{
            UUID uuid=UUID.fromString(key);double value=balance(uuid);
            if(value>0)result.put(uuid,value);
        }catch(IllegalArgumentException ignored){}
        return result;
    }
    void openInvsee(Player viewer,Player target){
        if(target==viewer){viewer.sendMessage("Utilise ton propre inventaire.");return;}
        inspect(viewer,new InvseeHolder(target.getUniqueId()),target.getName());
    }
    void openBotInventory(Player viewer,String id){
        if(!isLpcAdmin(viewer)||!features.displays.ids("bot").contains(id))return;
        var holder=new InvseeHolder(features.displays.botUuid(id));holder.bot=id;
        inspect(viewer,holder,"[BOT] "+id);
    }
    private void inspect(Player v,InvseeHolder h,String name){
        if(!authenticatedPlayer(v)||!isStaff(v))return;
        Inventory menu=Bukkit.createInventory(h,54,"§3Inventaire §f"+name);
        if(!refreshInspect(v,menu,h)){v.sendMessage("Inventaire indisponible.");return;}
        v.openInventory(menu);
        new org.bukkit.scheduler.BukkitRunnable(){
            public void run(){
                if(!v.isOnline()||v.getOpenInventory().getTopInventory().getHolder()!=h){cancel();return;}
                if(!refreshInspect(v,menu,h)){cancel();v.closeInventory();}
            }
        }.runTaskTimer(this,10L,10L);
    }
    private boolean available(Player v,InvseeHolder h){
        if(!authenticatedPlayer(v)||!isStaff(v)||v.isDead()||features.watching(v))return false;
        if(h.bot!=null)return isLpcAdmin(v)&&h.targetId.equals(features.displays.botUuid(h.bot));
        Player t=Bukkit.getPlayer(h.targetId);
        return t!=null&&t!=v&&authenticatedPlayer(t)&&!t.isDead()&&v.canSee(t)&&!features.watching(t);
    }
    private boolean editable(Player v){
        return isLpcAdmin(v)&&!features.watching(v)&&v.getGameMode()!=org.bukkit.GameMode.SPECTATOR;
    }
    private int inspectSlot(int raw){
        if(raw>=0&&raw<36)return raw;
        if(raw>=45&&raw<=48)return raw-9;
        return raw==50?40:-1;
    }
    private ItemStack readSlot(Player v,InvseeHolder h,int slot){
        ItemStack stack=slot>=41?v.getInventory().getItem(slot-41):h.bot==null?
            Bukkit.getPlayer(h.targetId).getInventory().getItem(slot):features.displays.stack(h.bot,slot);
        return stack==null||stack.getType().isAir()?null:stack.clone();
    }
    private void writeSlot(Player v,InvseeHolder h,int slot,ItemStack stack){
        if(slot>=41)v.getInventory().setItem(slot-41,stack);
        else if(h.bot==null)Bukkit.getPlayer(h.targetId).getInventory().setItem(slot,stack);
        else features.displays.stack(h.bot,slot,stack);
    }
    private boolean refreshInspect(Player v,Inventory menu,InvseeHolder h){
        if(!available(v,h))return false;
        for(int raw=0;raw<=50;raw++){
            int slot=inspectSlot(raw);if(slot<0)continue;
            ItemStack item=readSlot(v,h,slot);
            if(!java.util.Objects.equals(menu.getItem(raw),item))menu.setItem(raw,item);
        }
        menu.setItem(49,namedItem(Material.SHIELD,"§eMain secondaire →"));
        menu.setItem(52,namedItem(Material.PAPER,!editable(v)?"§cLecture seule":h.selected<0?"§aChoisir une pile":"§eChoisir la destination • clic droit pour annuler"));
        return true;
    }
    private boolean fits(int slot,ItemStack item){
        if(item==null||slot<36||slot>39)return true;
        String suffix=switch(slot){case 36->"_BOOTS";case 37->"_LEGGINGS";case 38->"_CHESTPLATE";default->"_HELMET";};
        return item.getAmount()==1&&(item.getType().name().endsWith(suffix)||slot==38&&item.getType()==Material.ELYTRA);
    }

    private ItemStack namedItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInvseeDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof InvseeHolder) event.setCancelled(true);
    }

    @EventHandler
    public void onInvseeClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if(!(top.getHolder() instanceof InvseeHolder h))return;
        boolean denied=event.isCancelled();event.setCancelled(true);
        if(denied||!(event.getWhoClicked() instanceof Player v)||!editable(v)||!available(v,h))return;
        if(event.getClick()==org.bukkit.event.inventory.ClickType.RIGHT){h.selected=-1;h.expected=null;refreshInspect(v,top,h);return;}
        if(event.getClick()!=org.bukkit.event.inventory.ClickType.LEFT||(event.getCursor()!=null&&!event.getCursor().getType().isAir()))return;
        int raw=event.getRawSlot();if(raw<0||raw>=event.getView().countSlots())return;
        int slot=raw<54?inspectSlot(raw):41+event.getView().convertSlot(raw);
        if(slot<0||slot>76)return;
        ItemStack now=readSlot(v,h,slot);
        if(!java.util.Objects.equals(now,event.getCurrentItem()==null||event.getCurrentItem().getType().isAir()?null:event.getCurrentItem())){
            h.selected=-1;refreshInspect(v,top,h);return;
        }
        if(h.selected<0){
            if(now!=null){h.selected=slot;h.expected=now;v.sendMessage("§e"+now.getAmount()+" × "+now.getType()+" : clique sur la destination.");}
            return;
        }
        int src=h.selected;h.selected=-1;
        ItemStack original=h.expected;h.expected=null;
        if(src==slot||src>=41&&slot>=41)return;
        if(!fits(src,now)||!fits(slot,original)){v.sendMessage("Emplacement d’armure incompatible.");return;}
        Bukkit.getScheduler().runTask(this,()->{
            if(v.getOpenInventory().getTopInventory().getHolder()!=h||!available(v,h)||!editable(v))return;
            if(!java.util.Objects.equals(original,readSlot(v,h,src))||!java.util.Objects.equals(now,readSlot(v,h,slot))){
                v.sendMessage("Inventaire modifié entre les clics. Recommence.");refreshInspect(v,top,h);return;
            }
            writeSlot(v,h,src,now);writeSlot(v,h,slot,original);
            if(h.bot!=null&&!features.displays.persistBot(h.bot)){
                writeSlot(v,h,slot,now);writeSlot(v,h,src,original);
                v.sendMessage("Échec de sauvegarde. Déplacement annulé.");
            }else getLogger().info("invsee "+v.getName()+" cible="+h.targetId+" cases="+src+"/"+slot+" objet="+original.getType()+" x"+original.getAmount());
            refreshInspect(v,top,h);v.updateInventory();
            if(h.bot==null)Bukkit.getPlayer(h.targetId).updateInventory();
        });
    }

    public boolean resetAuthAccount(String playerName){return auth!=null&&auth.resetAccount(playerName);}
    LarpersAntiCheat getAntiCheat(){return antiCheat;}
    public double lotteryPot(){return ledgerAmount("lottery.pot",0);}
    public int lotteryTicketCount(){return lotteryTickets().values().stream().mapToInt(Integer::intValue).sum();}
    private Map<String,Integer> lotteryTickets() {
        Map<String,Integer> tickets=new java.util.LinkedHashMap<>();
        var counts=data.getConfigurationSection("lottery.ticket-counts");
        if(counts!=null) {
            for(String id:counts.getKeys(false)) {
                int count=counts.getInt(id);
                if(count>0)tickets.put(id,count);
            }
        } else {
            for(String id:data.getStringList("lottery.tickets"))tickets.merge(id,1,Integer::sum);
        }
        return tickets;
    }
    private void setLotteryTickets(Map<String,Integer> tickets) {
        data.set("lottery.tickets",null);
        data.set("lottery.ticket-counts",null);
        if(!tickets.isEmpty())data.createSection("lottery.ticket-counts",tickets);
    }
    public boolean lotteryActive(){return data.getBoolean("lottery.active",false);}
    public long lotteryEndsAt(){return data.getLong("lottery.ends-at",0L);}
    private boolean isLpcAdminSender(CommandSender sender){return sender.isOp()||sender.hasPermission("larpers.admin");}
    public boolean isLpcAdmin(Player player){return isLpcAdminSender(player);}
    boolean isEconomyPlayer(Player player){return authenticatedPlayer(player)&&!player.isDead()&&!getConfig().getBoolean("network.auth-only",false)&&player.getGameMode()==org.bukkit.GameMode.SURVIVAL;}

    private org.bukkit.scheduler.BukkitTask lotteryTimer;

    private boolean startLottery(int minutes,String starter) {
        long end=System.currentTimeMillis()+minutes*60_000L;
        Object previousActive = data.get("lottery.active");
        Object previousEnd = data.get("lottery.ends-at");
        data.set("lottery.active",true);
        data.set("lottery.ends-at",end);
        if (!saveData()) {
            data.set("lottery.active",previousActive);
            data.set("lottery.ends-at",previousEnd);
            return false;
        }
        Bukkit.broadcastMessage(ChatColor.LIGHT_PURPLE+"§l✦ LOTERIE LARRY SMP ✦");
        Bukkit.broadcastMessage(ChatColor.YELLOW+"Une nouvelle loterie vient de commencer!");
        Bukkit.broadcastMessage(ChatColor.GREEN+"Ticket: 50 Larry | Durée: "+minutes+" minute(s) | Jackpot: "+format(lotteryPot()));
        Bukkit.broadcastMessage(ChatColor.AQUA+"Ouvre /lottery pour acheter tes tickets!");
        Bukkit.broadcastMessage(ChatColor.GRAY+"Lancée par "+starter+".");
        lotteryTimer=getServer().getScheduler().runTaskLater(this,()->finishLottery(true),minutes*60L*20L);
        return true;
    }
    private boolean finishLottery(boolean automatic) {
        if(!lotteryActive())return false;
        if(lotteryTimer!=null){lotteryTimer.cancel();lotteryTimer=null;}
        var tickets=lotteryTickets();
        if(tickets.isEmpty()) {
            long end = lotteryEndsAt();
            data.set("lottery.active",false);
            data.set("lottery.ends-at",0L);
            if (!saveData()) {
                data.set("lottery.active",true);
                data.set("lottery.ends-at",end);
                scheduleLotteryRetry();
                return false;
            }
            Bukkit.broadcastMessage(ChatColor.LIGHT_PURPLE+"[LOTERIE] Fin du tirage: aucun ticket vendu. Le jackpot est conservé.");
            return true;
        }
        if (drawLottery()) return true;
        scheduleLotteryRetry();
        return false;
    }

    private void scheduleLotteryRetry() {
        lotteryTimer = getServer().getScheduler().runTaskLater(this, () -> finishLottery(true), 1200L);
    }
    private String rankPrefix(Player p) {
        if(p.hasPermission("group.owner"))return ChatColor.DARK_RED+"[OWNER] ";
        if(isLpcAdmin(p))return ChatColor.RED+"[ADMIN] ";
        if(p.hasPermission("group.modo")||p.hasPermission("larpers.staff")||p.hasPermission("larpers.anticheat.mod"))return ChatColor.GREEN+"[MOD] ";
        return ChatColor.GRAY+"[JOUEUR] ";
    }
    private void updatePlayerTags() {
        File lobbyData = new File(getServer().getWorldContainer(), "../Lobby/plugins/LarpersCoin");
        File sharedDisplayFile = new File(lobbyData, "server-display.yml");
        long modified=sharedDisplayFile.lastModified(),size=sharedDisplayFile.length();
        if(cachedDisplay==null||modified!=displayMtime||size!=displaySize){cachedDisplay=sharedDisplayFile.isFile()?YamlConfiguration.loadConfiguration(sharedDisplayFile):getConfig();displayMtime=modified;displaySize=size;}
        FileConfiguration display=cachedDisplay;
        Set<UUID> online=new java.util.HashSet<>();
        for(Player p:Bukkit.getOnlinePlayers()) {
            UUID id=p.getUniqueId();online.add(id);
            int order=p.hasPermission("group.owner")?400:isLpcAdmin(p)?300:
                (p.hasPermission("group.modo")||p.hasPermission("larpers.staff")||p.hasPermission("larpers.anticheat.mod"))?200:100;
            if(p.getPlayerListOrder()!=order)p.setPlayerListOrder(order);
            String tag=rankPrefix(p)+(pactNumber(id)>0&&!data.getBoolean("pacts.hidden."+id)?"§6[Milliardaire] ":"")+ChatColor.WHITE+p.getName();if(!tag.equals(cachedTags.put(id,tag)))p.setPlayerListName(tag);
            String serverName=display.getString("server-display.name",getConfig().getString("server-display.name","Larry SMP"));
            String serverIp=display.getString("server-display.ip",getConfig().getString("server-display.ip","Non configurée"));
            if(serverIp.isBlank()||serverIp.equalsIgnoreCase("Non configurée"))serverIp="play.larry-smp.ca";
            String status=lotteryActive()?ChatColor.LIGHT_PURPLE+"✦ LOTERIE • "+format(lotteryPot())+" Larry ✦":ChatColor.GRAY+"Bienvenue sur le SMP";
            String header=ChatColor.GOLD+serverName,footer=status+ChatColor.DARK_GRAY+" | "+ChatColor.YELLOW+"IP: "+serverIp+ChatColor.DARK_GRAY+" | "+ChatColor.GREEN+"Ping: "+p.getPing()+" ms";
            if(!(header+"\n"+footer).equals(cachedHeaders.put(id,header+"\n"+footer)))p.setPlayerListHeaderFooter(header,footer);
        }
        cachedTags.keySet().retainAll(online);cachedHeaders.keySet().retainAll(online);
    }
    // Only used for movement compatibility. No authentication or rank decisions.
    static String proxyEdition(Player p) {
        for(var property:p.getPlayerProfile().getProperties()){
            if(!"larry_edition".equals(property.getName())) continue;
            String value=property.getValue();
            if(("education:"+p.getUniqueId()).equals(value))return "education";
            if(("bedrock:"+p.getUniqueId()).equals(value))return "bedrock";
        }
        return "java";
    }

    @EventHandler(priority=org.bukkit.event.EventPriority.LOWEST)
    public void onAnticheatJoin(PlayerJoinEvent event) {
        Player player=event.getPlayer();
        String edition=proxyEdition(player);
        if(edition.equals("java"))return;
        getLogger().info("Edition confirmée par Velocity : "+player.getName()+" = "+edition);
        if(!Bukkit.getPluginManager().isPluginEnabled("GrimAC"))return;
        if(edition.equals("education")){
            applyGrimPermission(player,"grim.exempt",0,true);
        }else if(getConfig().getBoolean("anticheat.education-no-setback",true)){
            applyGrimPermission(player,"grim.nosetback",0,false);
        }
    }

    private void applyGrimPermission(Player player, String permission, int attempt, boolean fullExemption) {
        if (!player.isOnline()) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("GrimAC")) {
            if (attempt < 50) {
                Bukkit.getScheduler().runTaskLater(this,
                        () -> applyGrimPermission(player, permission, attempt + 1, fullExemption), 2L);
            } else {
                getLogger().warning("GrimAC indisponible; permission " + permission
                        + " non appliquée à " + player.getName() + ".");
            }
            return;
        }
        try {
            if(!player.hasPermission(permission)){var attachment = player.addAttachment(this);attachment.setPermission(permission, true);}
            GrimAbstractAPI api = GrimAPIProvider.get();
            GrimUser grimUser = api.getGrimUser(player.getUniqueId());
            if (grimUser == null) {
                if(fullExemption && player.hasPermission(permission)){
                    getLogger().info("GrimAC : permission Education active pour "+player.getName()+", aucun suivi Grim.");
                    return;
                }
                if (attempt < 50) {
                    Bukkit.getScheduler().runTaskLater(this,
                            () -> applyGrimPermission(player, permission, attempt + 1, fullExemption), 2L);
                } else {
                    getLogger().warning("GrimAC: utilisateur non prêt; permission " + permission
                            + " non confirmée pour " + player.getName() + ".");
                }
                return;
            }
            grimUser.updatePermissions();
            if (fullExemption) {
                getLogger().info("GrimAC: exemption complète (grim.exempt) appliquée à "
                        + player.getName() + " via EduFloodgate.");
            } else {
                getLogger().info("GrimAC: permission grim.nosetback appliquée à " + player.getName()
                        + " (détections et alertes conservées).");
            }
        } catch (Throwable ex) {
            getLogger().warning("Impossible d'appliquer " + permission + " à " + player.getName()
                    + ": " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    @EventHandler public void onPlayerJoin(PlayerJoinEvent e) {
        Player player=e.getPlayer();
        if(getConfig().getBoolean("network.auth-only",false)) {
            if(voidLobby!=null){voidLobby.floatAtCenter(player);if(auth!=null)auth.updateLobbyAnchor(player);}
        }
        Bukkit.getScheduler().runTask(this,()->updatePlayerTags());
    }
    @EventHandler public void onPlayerChat(AsyncPlayerChatEvent e) {
        e.setFormat(rankPrefix(e.getPlayer())+ChatColor.WHITE+"%1$s"+ChatColor.DARK_GRAY+" » "+ChatColor.RESET+"%2$s");
    }

    private boolean drawLottery() {
        var tickets=lotteryTickets();
        var beforeTickets=new java.util.LinkedHashMap<>(tickets);
        if (tickets.isEmpty()) return false;
        tickets.keySet().removeIf(id->{try{UUID.fromString(id);return false;}catch(IllegalArgumentException ex){return true;}});
        if(tickets.isEmpty()){getLogger().severe("Tirage suspendu: aucun ticket valide. Données conservées.");return false;}
        int winningTicket=ThreadLocalRandom.current().nextInt(tickets.values().stream().mapToInt(Integer::intValue).sum());
        UUID winnerUuid=null;
        for(var entry:tickets.entrySet()) {
            winningTicket-=entry.getValue();
            if(winningTicket<0){winnerUuid=UUID.fromString(entry.getKey());break;}
        }
        if(winnerUuid==null)return false;
        double jackpot = lotteryPot();
        if (!Double.isFinite(jackpot) || jackpot <= 0.0 || !Double.isFinite(balance(winnerUuid) + jackpot)) {
            getLogger().severe("Tirage annulé: jackpot ou solde du gagnant invalide.");
            return false;
        }
        double beforeBalance=balance(winnerUuid);long beforeEnd=lotteryEndsAt();
        List<String> beforeRecords=data.getStringList("transactions");
        double winnerBalance;try{winnerBalance=AntiDuplication.add(beforeBalance,jackpot);}catch(ArithmeticException|IllegalArgumentException ex){getLogger().severe("Jackpot hors limite : tirage suspendu.");return false;}
        setLedgerAmount("balances."+key(winnerUuid),winnerBalance);
        setLotteryTickets(Map.of());
        setLedgerAmount("lottery.pot", 0.0);
        data.set("lottery.active",false);data.set("lottery.ends-at",0L);
        appendTransaction("LOTTERY_WIN",new UUID(0L,0L),winnerUuid,jackpot);
        if(!saveData()){setLedgerAmount("balances."+key(winnerUuid),beforeBalance);setLotteryTickets(beforeTickets);setLedgerAmount("lottery.pot",jackpot);data.set("lottery.active",true);data.set("lottery.ends-at",beforeEnd);data.set("transactions",beforeRecords);getLogger().severe("Tirage annulé : sauvegarde impossible. Réessayer /lottery draw.");return false;}
        OfflinePlayer winner = Bukkit.getOfflinePlayer(winnerUuid);
        Bukkit.broadcastMessage(ChatColor.GOLD + "[Larry] " + (winner.getName() == null ? "Un joueur" : winner.getName()) + " remporte la loterie : " + format(jackpot) + " !");
        return true;
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null || killer.getUniqueId().equals(event.getEntity().getUniqueId())||!isEconomyPlayer(killer)) return;
        UUID victim=event.getEntity().getUniqueId();
        String first=killer.getUniqueId().toString(),second=victim.toString();
        String pair=first.compareTo(second)<0?first+"_"+second:second+"_"+first;
        String cooldown="bounty-pairs."+pair;
        long previousKill=data.getLong(cooldown,0L),now=System.currentTimeMillis();
        if(now-previousKill<86400000L)return;
        String victimId = key(event.getEntity().getUniqueId());
        double bounty = bountyAmount(victim);
        if (!Double.isFinite(bounty) || bounty <= 0.0) return;
        if (!Double.isFinite(balance(killer.getUniqueId()) + bounty)) {
            getLogger().warning("Prime conservée: solde maximal atteint pour " + killer.getName());
            return;
        }
        double previous=balance(killer.getUniqueId());var history=data.getStringList("transactions");
        double after;try{after=AntiDuplication.add(previous,bounty);}catch(ArithmeticException|IllegalArgumentException ex){return;}
        setLedgerAmount("bounties." + victimId, 0.0);data.set(cooldown,now);
        setLedgerAmount("balances."+key(killer.getUniqueId()),after);
        appendTransaction("BOUNTY_WIN",new UUID(0L,0L),killer.getUniqueId(),bounty);
        if(!saveData()){data.set(cooldown,previousKill);setLedgerAmount("bounties."+victimId,bounty);setLedgerAmount("balances."+key(killer.getUniqueId()),previous);data.set("transactions",history);getLogger().warning("Prime non versée : sauvegarde impossible.");return;}
        Bukkit.broadcastMessage(ChatColor.GOLD + "[Larry] " + killer.getName() + " a récupéré la prime de " + format(bounty) + " sur " + event.getEntity().getName() + " !");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("invsee") && args.length == 1 && isStaff(sender)) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        if (command.getName().equalsIgnoreCase("eco") && args.length == 1 && sender.hasPermission("larpers.admin")) {
            return List.of("give", "take", "set").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if(command.getName().equalsIgnoreCase("lottery")&&args.length==1) {
            List<String> choices=isLpcAdminSender(sender)?List.of("menu","buy","start","draw"):List.of("menu","buy");
            return choices.stream().filter(s->s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}

