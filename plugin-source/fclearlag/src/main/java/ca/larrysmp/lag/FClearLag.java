package ca.larrysmp.lag;

import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import java.util.*;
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

    @Override public void onEnable(){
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
        if(e.getEntity() instanceof Item i)tracked.remove(i.getUniqueId());
    }
    private void second(){
        if(!work.isEmpty()||(!automatic&&!manual))return;
        remaining--;
        if(remaining==30||remaining==10||remaining==5){
            if(!tracked.isEmpty()||manual)announce("Nettoyage des ressources communes au sol dans "+remaining+" s.");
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
            if(manual||stacks>0)announce("Nettoyage terminé : "+units+" objets retirés ("+stacks+" piles).");
            reset();
        }
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String alias,String[] args){
        String action=args.length==0?"status":args[0].toLowerCase(Locale.ROOT);
        if(action.equals("status")){
            String next=!work.isEmpty()?"en cours":automatic||manual?"dans "+remaining+" s":"désactivé";
            sender.sendMessage(PREFIX+"Nettoyage "+next+" • "+tracked.size()+" piles suivies • âge minimum "+age/20+" s.");
            sender.sendMessage(PREFIX+"TPS sur 1 min : "+String.format(Locale.ROOT,"%.1f",Math.min(20,Bukkit.getTPS()[0])));
        }else if(action.equals("help")){
            sender.sendMessage(PREFIX+"/fclearlag status — délai, piles suivies et TPS.");
            if(sender.hasPermission(ADMIN))sender.sendMessage(PREFIX+"/fclearlag clear (préavis de 10 s), cancel ou reload.");
        }else if(!sender.hasPermission(ADMIN))sender.sendMessage(PREFIX+"Permission requise.");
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
        if(sender.hasPermission(ADMIN))actions.addAll(List.of("clear","cancel","reload"));
        return actions.stream().filter(x->x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
