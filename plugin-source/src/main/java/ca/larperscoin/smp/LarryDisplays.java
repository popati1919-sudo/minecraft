package ca.larperscoin.smp;

import java.util.*;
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
        key=new NamespacedKey(plugin,"classement");
        for(String name:List.of("holo","fakeplayer")) {
            var cmd=Objects.requireNonNull(plugin.getCommand(name));
            cmd.setExecutor(this);
            cmd.setTabCompleter((sender,c,label,args)->{
                if(!sender.hasPermission("larpers.admin")) return List.of();
                List<String> choices=args.length==1 ? (name.equals("holo") ?
                    List.of("creer","retirer","actualiser") : List.of("ajouter","retirer","liste","vider")) :
                    args.length==2 && name.equals("fakeplayer") && args[0].equalsIgnoreCase("retirer") ?
                    List.copyOf(bots.keySet()) : List.of();
                return choices.stream().filter(x->x.startsWith(args[args.length-1].toLowerCase(Locale.ROOT))).toList();
            });
        }
        Bukkit.getPluginManager().registerEvents(this,plugin);
        if(plugin.getConfig().getBoolean("network.auth-only",false))return;
        for(World world:Bukkit.getWorlds()) for(TextDisplay d:world.getEntitiesByClass(TextDisplay.class)) track(d);
        Bukkit.getScheduler().runTaskTimer(plugin,this::refresh,40L,600L);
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
        if(command.getName().equals("holo")){board(p,action);return true;}
        String name=args.length==2?args[1].toLowerCase(Locale.ROOT):"";
        if(action.equals("liste"))p.sendMessage("Bots ("+bots.size()+") "+String.join(", ",bots.keySet()));
        else if(action.equals("vider")){shutdown();p.sendMessage("Bots retirés.");}
        else if(action.equals("retirer"))p.sendMessage(remove(name)?"Bot retiré.":"Bot inconnu.");
        else if(action.equals("ajouter")&&name.matches("[a-z0-9_]{3,16}")){
            if(bots.size()>=20||bots.containsKey(name)||Bukkit.getPlayerExact(name)!=null){
                p.sendMessage("Nom déjà utilisé ou limite de 20 bots atteinte.");return true;
            }
            Mannequin bot=p.getWorld().spawn(p.getLocation(),Mannequin.class,m->{
                m.setPersistent(false);m.setInvulnerable(true);m.setAI(false);m.setGravity(false);
                m.setCollidable(false);m.setSilent(true);m.setRemoveWhenFarAway(false);
                m.customName(Component.text("[Bot] "+args[1]));m.setCustomNameVisible(true);
            });
            bots.put(name,bot);
            try{
                Object packet=Tab.add(bot);
                for(Player viewer:Bukkit.getOnlinePlayers())Tab.send(viewer,packet);
                p.sendMessage("Bot ajouté au monde et au TAB du SMP.");
            }catch(Exception ex){
                remove(name);plugin.getLogger().warning("TAB indisponible "+ex);
                p.sendMessage("Impossible de compléter le TAB, création annulée.");
            }
        }else p.sendMessage("/fakeplayer ajouter <nom> | retirer <nom> | liste | vider");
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
        if(m.isValid())m.remove();
        for(Player viewer:Bukkit.getOnlinePlayers())try{Tab.send(viewer,Tab.remove(m));}
        catch(Exception ex){plugin.getLogger().warning("Retrait TAB "+ex);}
        return true;
    }

    void shutdown(){for(String name:List.copyOf(bots.keySet()))remove(name);}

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
