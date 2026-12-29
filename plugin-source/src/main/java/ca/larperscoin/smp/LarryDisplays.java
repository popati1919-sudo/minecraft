package ca.larperscoin.smp;

import java.util.*;
import java.nio.charset.StandardCharsets;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;

final class LarryDisplays implements Listener {
    private final LarpersCoin core;
    private final LarpersFeatures features;
    private final YamlConfiguration db;
    private final java.util.function.BooleanSupplier save;
    LarryDisplays(LarpersFeatures features,LarpersCoin core,YamlConfiguration db,java.util.function.BooleanSupplier save) {
        this.features=features;
        this.core=core;this.db=db;this.save=save;
        Bukkit.getPluginManager().registerEvents(this,core);
        Bukkit.getScheduler().runTaskTimer(core,this::refreshTops,40L,600L);
        Bukkit.getScheduler().runTaskTimer(core,()->{
            for(String id:ids("bot")){
                var entity=Bukkit.getEntity(botUuid(id));
                if(entity instanceof LivingEntity npc&&managed(npc))applyMode(id,npc);
            }
        },20L,100L);
        Bukkit.getScheduler().runTask(core,()->Bukkit.getOnlinePlayers().forEach(this::sync));
    }
    Set<String> ids(String kind){
        var section=db.getConfigurationSection("displays."+kind);
        return section==null?Set.of():section.getKeys(false);
    }
    private static boolean managed(Entity e){return e.getScoreboardTags().contains("larry_display");}
    @EventHandler public void protect(EntityDamageEvent e){if(!managed(e.getEntity()))return;
        e.setCancelled(true);
        if(!(e.getEntity() instanceof LivingEntity npc))return;
        for(String id:ids("bot"))if(npc.getUniqueId().equals(botUuid(id))){
            if(!Set.of("SURVIVAL","ADVENTURE").contains(mode(id)))return;
            if(npc.getNoDamageTicks()>0)return;
            double hp=npc.getHealth()-e.getFinalDamage();
            if(hp>0){npc.setHealth(hp);npc.setNoDamageTicks(10);}
            else {
                npc.setHealth(20);npc.setNoDamageTicks(60);
                var home=db.getLocation("displays.bot."+id+".loc");
                if(home!=null&&home.isWorldLoaded())npc.teleport(home);
                broadcast(id,false);broadcast(id,true);
            }
            return;
        }}
    @EventHandler public void protectClick(PlayerInteractEntityEvent e){if(!managed(e.getRightClicked()))return;
        e.setCancelled(true);
        if(e.getHand()==org.bukkit.inventory.EquipmentSlot.HAND&&core.isLpcAdmin(e.getPlayer()))
            for(String id:ids("bot"))if(e.getRightClicked().getUniqueId().equals(botUuid(id)))core.openBotInventory(e.getPlayer(),id);}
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
                        case "GameType" -> t.getField(mode(id)).get(null);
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
    UUID botUuid(String id){
        String value=db.getString("displays.bot."+id+".uuid");
        return value==null?null:UUID.fromString(value);
    }
    private String mode(String id){return db.getString("displays.bot."+id+".mode","SURVIVAL");}
    ItemStack stack(String id,int slot){return db.getItemStack("displays.bot."+id+".items."+slot);}
    void stack(String id,int slot,ItemStack s){db.set("displays.bot."+id+".items."+slot,s);}
    boolean persistBot(String id){
        if(!save.getAsBoolean())return false;
        if(Bukkit.getEntity(botUuid(id)) instanceof LivingEntity npc)applyMode(id,npc);
        return true;
    }
    private void applyMode(String id,LivingEntity npc){
        boolean ghost=mode(id).equals("SPECTATOR");
        npc.setInvisible(ghost);npc.setCustomNameVisible(!ghost);
        npc.setInvulnerable(ghost||mode(id).equals("CREATIVE"));
        var eq=npc.getEquipment();if(eq==null)return;
        int i=0;
        for(var slot:List.of(org.bukkit.inventory.EquipmentSlot.HAND,org.bukkit.inventory.EquipmentSlot.FEET,
             org.bukkit.inventory.EquipmentSlot.LEGS,org.bukkit.inventory.EquipmentSlot.CHEST,
             org.bukkit.inventory.EquipmentSlot.HEAD,org.bukkit.inventory.EquipmentSlot.OFF_HAND)){
            int key=i==0?0:35+i;i++;
            ItemStack item=ghost?null:stack(id,key);
            if(!Objects.equals(eq.getItem(slot).getType().isAir()?null:eq.getItem(slot),item))eq.setItem(slot,item==null?null:item.clone());
        }
    }
    @EventHandler public void death(org.bukkit.event.entity.EntityDeathEvent event){
        if(managed(event.getEntity())){event.getDrops().clear();event.setDroppedExp(0);}
    }
    List<String> summary(){
        List<String> lines=new ArrayList<>();
        for(String id:ids("bot")){
            String path="displays.bot."+id;
            var npc=Bukkit.getEntity(botUuid(id));
            var loc=npc==null?db.getLocation(path+".loc"):npc.getLocation();
            var items=new ArrayList<String>();
            for(int i=0;i<41;i++){
                var s=stack(id,i);if(s!=null)items.add((i+1)+" • "+s.getType()+" ×"+s.getAmount());
            }
            lines.add("[BOT] "+db.getString(path+".name",id)+" · "+mode(id)+" · "+
                (npc instanceof LivingEntity living?Math.ceil(living.getHealth())+" PV":"zone déchargée")+
                (loc==null?"":" · "+loc.getBlockX()+", "+loc.getBlockY()+", "+loc.getBlockZ())+
                " — "+(items.isEmpty()?"Inventaire vide":String.join(", ",items)));
        }
        return lines;
    }
    private void refreshTops(){
        var cache=new HashMap<String,String>();
        for(String id:ids("holo")){
            String path="displays.holo."+id;
            String type=db.getString(path+".top");if(type==null)continue;
            if(Bukkit.getEntity(UUID.fromString(db.getString(path+".uuid"))) instanceof TextDisplay h&&managed(h)){
                int count=db.getInt(path+".count",5);
                String value=cache.computeIfAbsent(type+count,k->features.topText(type,count));
                if(!value.equals(h.getText()))h.setText(value);
            }
        }
    }
    boolean command(CommandSender s,String[] a){
        if(!(s instanceof Player p)||!core.isLpcAdmin(p)){s.sendMessage("Administrateur en jeu requis.");return true;}
        String kind=a[0].toLowerCase(Locale.ROOT);
        boolean bot=kind.equals("bot");
        String op=a.length>1?a[1].toLowerCase(Locale.ROOT):"list";
        String usage="/admin "+kind+" add <nom>"+(bot?"":" <texte>")+" | move <nom> | remove <nom> | list";
        usage+=bot?" | mode <nom> <survival|creative|adventure|spectator> | inv <nom>":" | top <nom> <argent|clans|primes> [1-10]";
        if(op.equals("list")){p.sendMessage(usage);p.sendMessage("En place : "+String.join(", ",ids(kind)));return true;}
        if(a.length<3||!a[2].matches("[A-Za-z0-9_]{1,16}")||!Set.of("add","move","remove","top","mode","inv").contains(op)){
            p.sendMessage(usage);return true;
        }
        String id=a[2].toLowerCase(Locale.ROOT), path="displays."+kind+"."+id;
        if(bot&&op.equals("inv")){if(botUuid(id)==null)p.sendMessage("Bot inconnu.");else core.openBotInventory(p,id);return true;}
        if(bot&&op.equals("mode")){
            if(a.length!=4||botUuid(id)==null||!Set.of("SURVIVAL","CREATIVE","SPECTATOR","ADVENTURE").contains(a[3].toUpperCase(Locale.ROOT))){p.sendMessage(usage);return true;}
            String previous=mode(id);db.set(path+".mode",a[3].toUpperCase(Locale.ROOT));
            if(!persistBot(id)){db.set(path+".mode",previous);p.sendMessage("Échec sauvegarde.");return true;}
            broadcast(id,false);broadcast(id,true);p.sendMessage(id+" : "+mode(id));return true;
        }
        boolean top=!bot&&op.equals("top");
        if(!top&&!Set.of("add","move","remove").contains(op)){p.sendMessage(usage);return true;}
        if(top&&(a.length<4||a.length>5||!Set.of("argent","clans","primes").contains(a[3])||a.length==5&&!a[4].matches("[1-9]|10"))){p.sendMessage(usage);return true;}
        int count=top&&a.length==5?Integer.parseInt(a[4]):5;
        Location loc=p.getLocation();
        if(!bot)loc.add(0,2,0);
        if(op.equals("add")||top){
            if(db.contains(path)||ids(kind).size()>=64||(bot&&Bukkit.getPlayerExact(a[2])!=null)){
                p.sendMessage("Nom déjà utilisé ou limite de 64 atteinte.");return true;
            }
            String text=String.join(" ",Arrays.copyOfRange(a,3,a.length));
            if(!bot&&(text.isBlank()||text.length()>240)){p.sendMessage(usage);return true;}
            Entity e=loc.getWorld().spawnEntity(loc,bot?EntityType.MANNEQUIN:EntityType.TEXT_DISPLAY);
            e.addScoreboardTag("larry_display");e.setInvulnerable(true);e.setGravity(false);e.setPersistent(true);
            if(e instanceof TextDisplay h){
                h.setBillboard(Display.Billboard.CENTER);
                h.setLineWidth(320);h.setText(top?features.topText(a[3],count):ChatColor.translateAlternateColorCodes('&',text.replace("|","\n")));
            }else if(e instanceof LivingEntity npc){
                npc.setAI(false);npc.setCollidable(false);npc.setRemoveWhenFarAway(false);
                npc.setCustomName("§b[BOT] §f"+a[2]);npc.setCustomNameVisible(true);
            }
            if(top){db.set(path+".top",a[3]);db.set(path+".count",count);}
            if(bot){db.set(path+".mode","SURVIVAL");applyMode(id,(LivingEntity)e);}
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
            if(bot)for(int i=0;i<41;i++)if(stack(id,i)!=null){p.sendMessage("Vide son inventaire avant de le retirer.");return true;}
            var previous=db.getConfigurationSection(path).getValues(false);
            db.set(path,null);
            if(!save.getAsBoolean()){db.createSection(path,previous);return true;}
            if(e!=null)e.remove();
            if(bot)broadcast(id,false);
        }
        p.sendMessage("Terminé : "+id);return true;
    }
}
