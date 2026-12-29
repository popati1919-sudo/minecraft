package ca.larperscoin.smp;

import java.util.*;
import java.nio.charset.StandardCharsets;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;

final class LarryDisplays implements Listener {
    private final LarpersCoin core;
    private final YamlConfiguration db;
    private final java.util.function.BooleanSupplier save;
    LarryDisplays(LarpersCoin core,YamlConfiguration db,java.util.function.BooleanSupplier save) {
        this.core=core;this.db=db;this.save=save;
        Bukkit.getPluginManager().registerEvents(this,core);
        Bukkit.getScheduler().runTask(core,()->Bukkit.getOnlinePlayers().forEach(this::sync));
    }
    Set<String> ids(String kind){
        var section=db.getConfigurationSection("displays."+kind);
        return section==null?Set.of():section.getKeys(false);
    }
    private static boolean managed(Entity e){return e.getScoreboardTags().contains("larry_display");}
    @EventHandler public void protect(EntityDamageEvent e){if(managed(e.getEntity())) e.setCancelled(true);}
    @EventHandler public void protectClick(PlayerInteractEntityEvent e){if(managed(e.getRightClicked()))e.setCancelled(true);}
    @EventHandler public void join(PlayerJoinEvent e){
        Bukkit.getScheduler().runTaskLater(core,()->{if(e.getPlayer().isOnline())sync(e.getPlayer());},20L);
    }
    private void sync(Player p){for(String id:ids("bot"))tab(p,id,true);}
    void close(){for(String id:ids("bot"))broadcast(id,false);}
    private void broadcast(String id,boolean add){for(Player p:Bukkit.getOnlinePlayers())tab(p,id,add);}
    private boolean warned;
    // Paper exposes a packet constructor for entries without a ServerPlayer.
    @SuppressWarnings({"unchecked","rawtypes"})
    private void tab(Player viewer,String id,boolean add){
        try {
            UUID uuid=UUID.nameUUIDFromBytes(("LarryBot:"+core.getServer().getPort()+":"+id).getBytes(StandardCharsets.UTF_8));
            String pkg="net.minecraft.network.protocol.game.ClientboundPlayerInfo";
            Object packet;
            if(!add) packet=Class.forName(pkg+"RemovePacket").getConstructor(List.class).newInstance(List.of(uuid));
            else {
                Class<?> update=Class.forName(pkg+"UpdatePacket");
                Class<?> entry=Class.forName(update.getName()+"$Entry");
                Class action=Class.forName(update.getName()+"$Action");
                EnumSet actions=EnumSet.noneOf(action);
                for(String key:List.of("ADD_PLAYER","UPDATE_LISTED","UPDATE_DISPLAY_NAME","UPDATE_GAME_MODE","UPDATE_LIST_ORDER"))
                    actions.add(Enum.valueOf(action,key));
                var types=Arrays.stream(entry.getRecordComponents()).map(c->c.getType()).toArray(Class<?>[]::new);
                Object[] values=new Object[types.length];
                String name=db.getString("displays.bot."+id+".name",id);
                for(int i=0;i<types.length;i++){
                    Class<?> t=types[i];
                    values[i]=switch(t.getSimpleName()){
                        case "UUID" -> uuid;
                        case "GameProfile" -> t.getConstructor(UUID.class,String.class).newInstance(uuid,name);
                        case "boolean" -> true;
                        case "int" -> 0;
                        case "GameType" -> t.getField("SURVIVAL").get(null);
                        case "Component" -> t.getMethod("literal",String.class).invoke(null,"[BOT] "+name);
                        case "Optional" -> Optional.empty();
                        default -> null;
                    };
                }
                Object data=entry.getConstructor(types).newInstance(values);
                packet=update.getConstructor(EnumSet.class,List.class).newInstance(actions,List.of(data));
            }
            Object handle=viewer.getClass().getMethod("getHandle").invoke(viewer);
            Object conn=handle.getClass().getField("connection").get(handle);
            conn.getClass().getMethod("send",Class.forName("net.minecraft.network.protocol.Packet")).invoke(conn,packet);
        }catch(ReflectiveOperationException|RuntimeException ex){
            if(!warned){core.getLogger().log(java.util.logging.Level.WARNING,"TAB des bots indisponible",ex);warned=true;}
        }
    }
    boolean command(CommandSender s,String[] a){
        if(!(s instanceof Player p)||!core.isLpcAdmin(p)){s.sendMessage("Administrateur en jeu requis.");return true;}
        String kind=a[0].toLowerCase(Locale.ROOT);
        boolean bot=kind.equals("bot");
        String op=a.length>1?a[1].toLowerCase(Locale.ROOT):"list";
        String usage="/admin "+kind+" add <nom>"+(bot?"":" <texte>")+" | move <nom> | remove <nom> | list";
        if(op.equals("list")){p.sendMessage(usage);p.sendMessage("En place : "+String.join(", ",ids(kind)));return true;}
        if(a.length<3||!a[2].matches("[A-Za-z0-9_]{1,16}")||!Set.of("add","move","remove").contains(op)){
            p.sendMessage(usage);return true;
        }
        String id=a[2].toLowerCase(Locale.ROOT), path="displays."+kind+"."+id;
        Location loc=p.getLocation();
        if(!bot)loc.add(0,2,0);
        if(op.equals("add")){
            if(db.contains(path)||ids(kind).size()>=64||(bot&&Bukkit.getPlayerExact(a[2])!=null)){
                p.sendMessage("Nom déjà utilisé ou limite de 64 atteinte.");return true;
            }
            String text=String.join(" ",Arrays.copyOfRange(a,3,a.length));
            if(!bot&&(text.isBlank()||text.length()>240)){p.sendMessage(usage);return true;}
            Entity e=loc.getWorld().spawnEntity(loc,bot?EntityType.MANNEQUIN:EntityType.TEXT_DISPLAY);
            e.addScoreboardTag("larry_display");e.setInvulnerable(true);e.setGravity(false);e.setPersistent(true);
            if(e instanceof TextDisplay h){
                h.setBillboard(Display.Billboard.CENTER);
                h.setText(ChatColor.translateAlternateColorCodes('&',text.replace("|","\n")));
            }else if(e instanceof LivingEntity npc){
                npc.setAI(false);npc.setCollidable(false);npc.setRemoveWhenFarAway(false);
                npc.setCustomName("§b[BOT] §f"+a[2]);npc.setCustomNameVisible(true);
            }
            db.set(path+".name",a[2]);db.set(path+".uuid",e.getUniqueId().toString());db.set(path+".loc",loc);
            if(!save.getAsBoolean()){e.remove();db.set(path,null);p.sendMessage("Sauvegarde impossible.");return true;}
            if(bot)broadcast(id,true);
            p.sendMessage("Ajouté : "+a[2]);return true;
        }
        Location old=db.getLocation(path+".loc");
        if(old==null||!old.isWorldLoaded()){p.sendMessage("Nom inconnu ou monde non chargé.");return true;}
        old.getChunk().load(false);
        Entity e=Bukkit.getEntity(UUID.fromString(db.getString(path+".uuid")));
        if(e!=null&&!managed(e)){p.sendMessage("Entité inattendue.");return true;}
        if(op.equals("move")){
            if(e==null||!e.teleport(loc)){p.sendMessage("Déplacement impossible.");return true;}
            db.set(path+".loc",loc);
            if(!save.getAsBoolean()){e.teleport(old);db.set(path+".loc",old);return true;}
        }else{
            var previous=db.getConfigurationSection(path).getValues(false);
            db.set(path,null);
            if(!save.getAsBoolean()){db.createSection(path,previous);return true;}
            if(e!=null)e.remove();
            if(bot)broadcast(id,false);
        }
        p.sendMessage("Terminé : "+id);return true;
    }
}
