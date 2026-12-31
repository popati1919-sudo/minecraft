package ca.larrysmp.lag;

import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import java.util.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.*;
import org.bukkit.plugin.java.JavaPlugin;

public final class FClearLag extends JavaPlugin implements Listener {
    private final Set<Material> allowed=EnumSet.noneOf(Material.class);
    private final Set<String> excluded=new HashSet<>();
    private final Map<UUID,Integer> tracked=new HashMap<>();
    private final Deque<UUID> work=new ArrayDeque<>();
    private int interval,age,batch,remaining,stacks,units;
    private boolean automatic,manual;
    private static final String ADMIN="larrysmp.fclearlag.admin";
    private static final String PREFIX="§2§lLarry §8» §f";

    private NamespacedKey deadlineKey,ownerKey;
    private final NavigableMap<Long,Set<UUID>> deadlines=new TreeMap<>();
    private final Map<UUID,Drop> drops=new HashMap<>();
    private final Map<UUID,Integer> deleted=new HashMap<>();
    private long lastSecond;
    private record Drop(long due,UUID owner){}
    private static final int[] WARNINGS={60,30,10,5,4,3,2,1};
    private static boolean warning(int seconds){
        for(int t:WARNINGS)if(t==seconds)return true;
        return false;
    }
    private static String duration(int seconds){return seconds==60?"1 minute":seconds+" s";}
    private boolean admin(CommandSender sender){
        if(sender instanceof ConsoleCommandSender)return true;
        if(!(sender instanceof Player player))return false;
        if(player.hasPermission(ADMIN))return true;
        var plugin=Bukkit.getPluginManager().getPlugin("LarpersCoin");
        if(plugin==null||!plugin.isEnabled())return false;
        try{
            return Boolean.TRUE.equals(plugin.getClass().getMethod("isLpcAdmin",Player.class).invoke(plugin,player));
        }catch(ReflectiveOperationException ex){return false;}
    }
    private static long deadline(long nowMillis){return (nowMillis+999L)/1000L+600L;}
    private void forget(UUID id){
        Drop old=drops.remove(id);
        if(old==null)return;
        Set<UUID> group=deadlines.get(old.due());
        if(group!=null){
            group.remove(id);
            if(group.isEmpty())deadlines.remove(old.due());
        }
    }
    private void remember(Item item,Drop d){
        UUID id=item.getUniqueId();
        forget(id);
        tracked.remove(id);
        drops.put(id,d);
        deadlines.computeIfAbsent(d.due(),k->new LinkedHashSet<>()).add(id);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void thrown(org.bukkit.event.player.PlayerDropItemEvent event){
        Item item=event.getItemDrop();
        if(!automatic||excluded.contains(item.getWorld().getName())||item.isUnlimitedLifetime()||item.isInvulnerable())return;
        Drop d=new Drop(deadline(System.currentTimeMillis()),event.getPlayer().getUniqueId());
        var p=item.getPersistentDataContainer();
        p.set(deadlineKey,PersistentDataType.LONG,d.due());
        p.set(ownerKey,PersistentDataType.STRING,d.owner().toString());
        remember(item,d);
    }
    private void restore(Item item){
        var p=item.getPersistentDataContainer();
        Long due=p.get(deadlineKey,PersistentDataType.LONG);
        String owner=p.get(ownerKey,PersistentDataType.STRING);
        if(due==null||owner==null)return;
        try{remember(item,new Drop(due,UUID.fromString(owner)));}catch(IllegalArgumentException ignored){}
    }
    @EventHandler public void added(com.destroystokyo.paper.event.entity.EntityAddToWorldEvent e){
        if(e.getEntity() instanceof Item item)restore(item);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void preventEarlyDespawn(ItemDespawnEvent e){
        if(automatic&&drops.containsKey(e.getEntity().getUniqueId())&&!excluded.contains(e.getEntity().getWorld().getName()))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void separateTimers(ItemMergeEvent e){
        if(!Objects.equals(drops.get(e.getEntity().getUniqueId()),drops.get(e.getTarget().getUniqueId())))e.setCancelled(true);
    }
    private void tell(UUID owner,String text){
        Player p=Bukkit.getPlayer(owner);
        if(p!=null)p.sendMessage(PREFIX+text);
    }
    private void reminders(){
        long now=System.currentTimeMillis()/1000L;
        if(now==lastSecond)return;
        lastSecond=now;
        if(!automatic)return;
        for(int seconds:WARNINGS){
            Set<UUID> owners=new HashSet<>();
            for(UUID id:deadlines.getOrDefault(now+seconds,Set.of()))owners.add(drops.get(id).owner());
            for(UUID owner:owners)tell(owner,"§eObjets jetés : suppression dans "+duration(seconds)+". Ramasse-les !");
        }
        deleted.forEach((owner,count)->tell(owner,"§cObjets jetés supprimés : "+count+"."));
        deleted.clear();
    }
    private void expire(){
        if(!automatic)return;
        long now=System.currentTimeMillis()/1000L;
        for(int i=0;i<batch&&!deadlines.isEmpty()&&deadlines.firstKey()<=now;i++){
            UUID id=deadlines.firstEntry().getValue().iterator().next();
            Drop d=drops.get(id);
            forget(id);
            if(!(Bukkit.getEntity(id) instanceof Item item)||!item.isValid()||item.isUnlimitedLifetime()
                    ||item.isInvulnerable()||excluded.contains(item.getWorld().getName()))continue;
            int amount=item.getItemStack().getAmount();
            item.remove();
            deleted.merge(d.owner(),amount,Integer::sum);
        }
    }
    @Override public void onEnable(){
        deadlineKey=new NamespacedKey(this,"due");
        ownerKey=new NamespacedKey(this,"owner");
        lastSecond=System.currentTimeMillis()/1000L;
        for(World world:Bukkit.getWorlds())for(Item item:world.getEntitiesByClass(Item.class))restore(item);
        saveDefaultConfig();
        configure();
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskTimer(this,this::second,20L,20L);
        Bukkit.getScheduler().runTaskTimer(this,this::process,1L,1L);
    }
    private void configure(){
        reloadConfig();
        var c=getConfig();
        automatic=c.getBoolean("automatique",true);
        interval=Math.clamp(c.getInt("intervalle-secondes",180),60,86400);
        age=20*Math.clamp(c.getInt("age-minimum-secondes",120),30,86400);
        batch=Math.clamp(c.getInt("lots-par-tick",64),1,500);
        excluded.clear();excluded.addAll(c.getStringList("mondes-exclus"));
        allowed.clear();
        for(String raw:c.getStringList("materiaux")){
            Material m=Material.matchMaterial(raw);
            if(m!=null&&m.isItem()&&m.getMaxStackSize()==64)allowed.add(m);
            else getLogger().warning("Matériau ignoré : "+raw);
        }
        work.clear();reset();
    }
    private void reset(){remaining=interval;manual=false;}
    private void announce(String s){
        getLogger().info(s);
        for(Player p:Bukkit.getOnlinePlayers())if(!excluded.contains(p.getWorld().getName()))p.sendMessage(PREFIX+s);
    }
    private boolean ordinary(Item item){
        var stack=item.getItemStack();
        return allowed.contains(stack.getType())&&!stack.hasItemMeta()&&item.getOwner()==null
            &&item.getThrower()==null&&item.customName()==null&&!item.isInvulnerable()
            &&item.getScoreboardTags().isEmpty()&&item.getPersistentDataContainer().isEmpty()
            &&item.isPersistent()&&!item.isGlowing()&&!item.isUnlimitedLifetime()
            &&!excluded.contains(item.getWorld().getName());
    }
    private void track(Item item){if(ordinary(item))tracked.put(item.getUniqueId(),item.getTicksLived());}

    // Only known block and non-player living entity sources are eligible.
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void block(BlockDropItemEvent e){e.getItems().forEach(this::track);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void drop(EntityDropItemEvent e){
        if(e.getEntity() instanceof LivingEntity && !(e.getEntity() instanceof Player))track(e.getItemDrop());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void merge(ItemMergeEvent e){
        Item target=e.getTarget(),source=e.getEntity();
        if(!tracked.containsKey(source.getUniqueId())||!ordinary(source)||!ordinary(target))
            tracked.remove(target.getUniqueId());
        else tracked.computeIfPresent(target.getUniqueId(),(id,start)->target.getTicksLived());
    }
    @EventHandler public void removed(EntityRemoveFromWorldEvent e){
        if(e.getEntity() instanceof Item i){tracked.remove(i.getUniqueId());forget(i.getUniqueId());}
    }
    private void second(){
        if(!work.isEmpty()||(!automatic&&!manual))return;
        remaining--;
        if(warning(remaining)){
            if(!tracked.isEmpty()||manual)announce("Nettoyage des ressources communes au sol dans "+duration(remaining)+".");
        }
        if(remaining<=0){
            stacks=units=0;
            work.addAll(tracked.keySet());
            if(work.isEmpty()){
                if(manual)announce("Aucun objet suivi à nettoyer.");
                reset();
            }
        }
    }
    private void process(){
        reminders();
        expire();
        if(work.isEmpty())return;
        for(int i=0;i<batch&&!work.isEmpty();i++){
            UUID id=work.removeFirst();
            if(!tracked.containsKey(id))continue;
            if(!(Bukkit.getEntity(id) instanceof Item item)||!item.isValid()||!ordinary(item)){
                tracked.remove(id);continue;
            }
            if(item.getTicksLived()-tracked.get(id)<age)continue;
            int amount=item.getItemStack().getAmount();
            item.remove();tracked.remove(id);stacks++;units+=amount;
        }
        if(work.isEmpty()){
            if(manual||stacks>0)announce("Nettoyage terminé • Objets supprimés : "+units+" ("+stacks+" piles).");
            reset();
        }
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String alias,String[] args){
        String action=args.length==0?"status":args[0].toLowerCase(Locale.ROOT);
        if(action.equals("status")){
            String next=!work.isEmpty()?"en cours":automatic||manual?"dans "+remaining+" s":"désactivé";
            sender.sendMessage(PREFIX+"Ressources communes : nettoyage "+next+" • "+tracked.size()+" piles suivies • âge minimum "+age/20+" s.");
            sender.sendMessage(PREFIX+"Objets jetés : 10 minutes par pile • "+drops.size()+" piles suivies.");
            sender.sendMessage(PREFIX+"TPS sur 1 min : "+String.format(Locale.ROOT,"%.1f",Math.min(20,Bukkit.getTPS()[0])));
        }else if(action.equals("help")){
            sender.sendMessage(PREFIX+"/fclearlag status — délai, piles suivies et TPS.");
            if(admin(sender))sender.sendMessage(PREFIX+"/fclearlag clear (préavis de 10 s), cancel ou reload.");
        }else if(!admin(sender))sender.sendMessage(PREFIX+"Permission requise.");
        else switch(action){
            case "clear" -> {
                if(manual||!work.isEmpty()||(automatic&&remaining<=10))sender.sendMessage(PREFIX+"Nettoyage déjà prévu ou en cours.");
                else {manual=true;remaining=10;announce("Nettoyage des ressources communes au sol dans 10 s.");}
            }
            case "cancel" -> {
                if(!manual&&!automatic&&work.isEmpty())sender.sendMessage(PREFIX+"Aucun nettoyage prévu.");
                else{work.clear();reset();announce("Nettoyage annulé. Les objets déjà retirés ne sont pas restaurés.");}
            }
            case "reload" -> {configure();sender.sendMessage(PREFIX+"Configuration rechargée et délai réinitialisé.");}
            default -> sender.sendMessage(PREFIX+"Utilise /fclearlag help.");
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String alias,String[] args){
        if(args.length!=1)return List.of();
        var actions=new ArrayList<>(List.of("status","help"));
        if(admin(sender))actions.addAll(List.of("clear","cancel","reload"));
        return actions.stream().filter(x->x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
