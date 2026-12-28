package ca.larperscoin.smp;

import net.luckperms.api.LuckPermsProvider;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.Consumer;

/** Shared admission queue: Lobby requests, SMP reserves places and checks actual staff roles. */
final class NetworkQueue implements Listener {
    private static final long REQUEST_TTL=60_000L, GRANT_TTL=60_000L;
    private int capacity() { return Math.min(100, Bukkit.getMaxPlayers()); }
    private final JavaPlugin plugin;
    private final Path directory;
    private final boolean lobby;
    private final Predicate<Player> authenticated;
    private final Consumer<Player> transfer;
    private final Map<UUID,Long> waiting=new LinkedHashMap<>();
    private final Map<UUID,Long> sent=new HashMap<>();
    private final Map<UUID,Long> lastTransfer=new HashMap<>();
    private final Map<UUID,Long> refreshed=new HashMap<>();
    private final Map<UUID,Role> roles=new HashMap<>();
    private final Set<UUID> loading=new HashSet<>();
    private long lastWarning;
    private long lastCleanup;
    private final java.util.concurrent.atomic.AtomicBoolean publishingPositions=new java.util.concurrent.atomic.AtomicBoolean();
    private record Request(UUID id,long created,long expires){}
    private record Grant(long expires,boolean priority){}
    private record Role(boolean priority,long expires){}
    NetworkQueue(JavaPlugin plugin,Path directory,boolean lobby,Predicate<Player> authenticated,Consumer<Player> transfer){
        this.plugin=plugin;this.directory=directory;this.lobby=lobby;this.authenticated=authenticated;this.transfer=transfer;
        plugin.getLogger().info("File réseau " + (lobby ? "Lobby" : "SMP") + " : " + directory.toAbsolutePath().normalize());
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,()->{try{
            Files.createDirectories(directory);
            if(lobby)tickLobby();else tickSmp();
        }catch(Exception ex){long now=System.currentTimeMillis();if(now-lastWarning>30_000){lastWarning=now;plugin.getLogger().warning("File SMP : "+ex.getMessage());}}},20L,20L);
    }
    private Path path(UUID id,String suffix){return directory.resolve(id+"."+suffix);}
    private void write(Path target,String value)throws IOException{
        Path tmp=Files.createTempFile(directory,"queue-",".tmp");
        try{Files.writeString(tmp,value);try{Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
        catch(AtomicMoveNotSupportedException ex){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}}
        finally{Files.deleteIfExists(tmp);}
    }
    private UUID id(Path file,String suffix){try{return UUID.fromString(file.getFileName().toString().replace("."+suffix,""));}catch(IllegalArgumentException ex){return null;}}
    private Request request(UUID id,long now){
        try{var fields=Files.readString(path(id,"request")).split(" ");long created=Long.parseLong(fields[0]),expires=Long.parseLong(fields[1]);return created<=now&&expires>now&&expires<=now+REQUEST_TTL+5000?new Request(id,created,expires):null;}
        catch(Exception ex){return null;}
    }
    private Grant grant(UUID id,long now){
        try{var fields=Files.readString(path(id,"grant")).split(" ");long expires=Long.parseLong(fields[0]);return expires>now&&expires<=now+GRANT_TTL+5000?new Grant(expires,fields[1].equals("staff")):null;}
        catch(Exception ex){return null;}
    }
    void enqueue(Player p){
        if(!lobby||!authenticated.test(p))return;
        if(waiting.putIfAbsent(p.getUniqueId(),System.currentTimeMillis())!=null){
            p.sendActionBar(net.kyori.adventure.text.Component.text("Tu es déjà dans la file SMP. Ta position est conservée."));return;
        }
        p.sendMessage("§aFile Larry SMP : demande enregistrée. Tu rejoindras automatiquement le SMP dès qu'une place sera disponible.");
    }
    private void tickLobby()throws IOException{
        long now=System.currentTimeMillis();
        if(now-lastCleanup>=60_000){
            lastCleanup=now;
            try(var files=Files.newDirectoryStream(directory,"*.request")){
                for(Path file:files){
                    UUID id=id(file,"request");
                    if(id!=null&&!waiting.containsKey(id)&&request(id,now)==null)Files.deleteIfExists(file);
                }
            }
        }
        for(var entry:new ArrayList<>(waiting.entrySet())){
            UUID id=entry.getKey();Player p=Bukkit.getPlayer(id);
            if(p==null||!authenticated.test(p)){
                waiting.remove(id);sent.remove(id);refreshed.remove(id);lastTransfer.remove(id);
                Files.deleteIfExists(path(id,"request"));
                continue;
            }
            var reservation=grant(id,now);
            if(reservation!=null){
                if(!Objects.equals(sent.get(id),reservation.expires()) || now-lastTransfer.getOrDefault(id,0L)>=3000){
                    lastTransfer.put(id,now);
                    sent.put(id,reservation.expires());transfer.accept(p);
                }
                continue;
            }
            if(sent.remove(id)!=null)refreshed.remove(id);
            if(now-refreshed.getOrDefault(id,0L)>=5000){write(path(id,"request"),entry.getValue()+" "+(now+REQUEST_TTL));refreshed.put(id,now);}
            String display="§eFile d'attente : vérification des places...";
            try{String[] fields=Files.readString(path(id,"position")).split(" ");if(Long.parseLong(fields[0])>now)display="§6Larry SMP §7| §ePosition "+fields[1]+" / "+fields[2];}catch(Exception ignored){}
            p.sendActionBar(net.kyori.adventure.text.Component.text(org.bukkit.ChatColor.stripColor(display)));
        }
    }
    private Role role(UUID id,long now){
        Role current=roles.get(id);
        if(current!=null&&current.expires()>now)return current;
        if(Bukkit.getOfflinePlayer(id).isOp()){Role op=new Role(true,now+5000);roles.put(id,op);return op;}
        if(!Bukkit.getPluginManager().isPluginEnabled("LuckPerms"))return new Role(false,now+5000);
        if(loading.size()>=16)return null;
        if(loading.add(id)){
            try{
                LuckPermsProvider.get().getUserManager().loadUser(id).orTimeout(3,java.util.concurrent.TimeUnit.SECONDS).whenComplete((user,error)->{
                    boolean priority=false;
                    if(error==null&&user!=null){
                        var permission=user.getCachedData().getPermissionData();
                        priority=Set.of("owner","admin","mod","modo","moderator").contains(user.getPrimaryGroup().toLowerCase(Locale.ROOT))
                            ||permission.checkPermission("group.owner").asBoolean()
                            ||permission.checkPermission("larpers.admin").asBoolean()
                            ||permission.checkPermission("larpers.staff").asBoolean()
                            ||permission.checkPermission("larpers.anticheat.mod").asBoolean();
                    }
                    final boolean allowed=priority;
                    Bukkit.getScheduler().runTask(plugin,()->{loading.remove(id);roles.put(id,new Role(allowed,System.currentTimeMillis()+(error==null?15000:1000)));});
                });
            }catch(RuntimeException ex){loading.remove(id);roles.put(id,new Role(false,now+5000));}
        }
        return null;
    }
    private void tickSmp()throws IOException{
        long now=System.currentTimeMillis();List<Request> requests=new ArrayList<>();
        Set<UUID> online=new HashSet<>();for(Player p:Bukkit.getOnlinePlayers())online.add(p.getUniqueId());
        Set<UUID> reserved=new HashSet<>();
        try(var files=Files.newDirectoryStream(directory,"*.grant")){
            for(Path file:files){UUID id=id(file,"grant");if(id==null)continue;
                if(online.contains(id)||grant(id,now)==null)Files.deleteIfExists(file);else reserved.add(id);
            }
        }
        try(var files=Files.newDirectoryStream(directory,"*.request")){
            for(Path file:files){UUID id=id(file,"request");if(id==null)continue;
                Request request=request(id,now);
                if(online.contains(id)||request==null){Files.deleteIfExists(path(id,"position"));continue;}
                if(!reserved.contains(id))requests.add(request);
            }
        }
        requests.sort(Comparator.comparingLong(Request::created).thenComparing(r->r.id().toString()));
        int occupied=online.size()+reserved.size();
        List<Request> remaining=new ArrayList<>();
        // Staff grants are issued first, even when normal admission is full.
        for(Request request:requests){
            Role role=role(request.id(),now);
            if(role!=null&&role.priority()){write(path(request.id(),"grant"),(now+GRANT_TTL)+" staff");occupied++;}
            else remaining.add(request);
        }
        List<Request> queued=new ArrayList<>();
        for(Request request:remaining){
            Role role=role(request.id(),now);
            if(role!=null&&occupied<capacity()){write(path(request.id(),"grant"),(now+GRANT_TTL)+" normal");occupied++;}
            else queued.add(request);
        }
        if(publishingPositions.compareAndSet(false,true)){
            Bukkit.getScheduler().runTaskAsynchronously(plugin,()->{
                try { publishPositions(queued,now); }
                catch(IOException ex){plugin.getLogger().warning("Positions de la file indisponibles : "+ex.getMessage());}
                finally { publishingPositions.set(false); }
            });
        }
        roles.entrySet().removeIf(e->e.getValue().expires()<now-60_000);
    }

    private void publishPositions(List<Request> queued,long now)throws IOException{
        for(int i=0;i<queued.size();i++){
            Path positionFile=path(queued.get(i).id(),"position");
            String position=" "+(i+1)+" "+queued.size();
            String previous="";
            if(Files.exists(positionFile)) {
                try { previous=Files.readString(positionFile); }
                catch(NoSuchFileException ignored) { }
            }
            int separator=previous.indexOf(' ');
            if(separator<0||!position.equals(previous.substring(separator))||
                !previous.substring(0,separator).matches("[0-9]{1,15}")||
                Long.parseLong(previous.substring(0,separator))<=now+1000) {
                write(positionFile,(now+5000)+position);
            }
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void preLogin(AsyncPlayerPreLoginEvent e){
        if(lobby||e.getLoginResult()!=AsyncPlayerPreLoginEvent.Result.ALLOWED)return;
        if(grant(e.getUniqueId(),System.currentTimeMillis())==null) {
            plugin.getLogger().warning("Connexion SMP refusée : aucune réservation active pour " + e.getUniqueId()
                    + " dans " + directory.toAbsolutePath().normalize());
            e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,"Passe par la file d'attente du Lobby Larry SMP.");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void fullCheck(io.papermc.paper.event.player.PlayerServerFullCheckEvent e){
        if(lobby)return;
        UUID id=e.getPlayerProfile().getId();
        Grant reservation=id==null?null:grant(id,System.currentTimeMillis());
        if(reservation==null){e.deny(net.kyori.adventure.text.Component.text("Passe par la file d'attente du Lobby Larry SMP."));return;}
        if(reservation.priority()&&MarketPolicy.canAdmit(Bukkit.getOnlinePlayers().size(),true))e.allow(true);
        else if(Bukkit.getOnlinePlayers().size()>=capacity())e.deny(net.kyori.adventure.text.Component.text("SMP complet. Rejoins la file du Lobby."));
    }
    @EventHandler public void quit(PlayerQuitEvent e){
        if(!lobby)return;
        UUID id=e.getPlayer().getUniqueId();waiting.remove(id);refreshed.remove(id);
        sent.remove(id);lastTransfer.remove(id);
        try{Files.deleteIfExists(path(id,"request"));Files.deleteIfExists(path(id,"position"));}catch(IOException ignored){}
    }
}
