package ca.larrysmp.lag;

import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class FClearLag extends JavaPlugin implements Listener {
    private boolean automatic, manual;
    private long due;
    private int previous;
    private static final int PERIOD=600;
    private static final String ADMIN="larrysmp.fclearlag.admin";
    private static final String PREFIX="§2§lLarry §8» §f";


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

    @Override public void onEnable(){
        saveDefaultConfig();
        configure();
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskTimer(this,this::tick,1L,1L);
    }
    private void configure(){
        reloadConfig();
        automatic=getConfig().getBoolean("automatique",true);
        reset();
    }
    private void reset(){
        manual=false;
        due=System.nanoTime()+PERIOD*1_000_000_000L;
        previous=PERIOD;
    }
    private int remaining(){
        return (int)Math.max(0,(due-System.nanoTime()+999_999_999L)/1_000_000_000L);
    }
    private void announce(String message){
        getLogger().info(message);
        for(Player player:Bukkit.getOnlinePlayers())player.sendMessage(PREFIX+message);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void preventEarlyDespawn(ItemDespawnEvent event){
        if(automatic)event.setCancelled(true);
    }
    private void tick(){
        if(!automatic&&!manual)return;
        int left=remaining();
        if(left==previous)return;
        previous=left;
        if(warning(left))announce("§eTous les objets au sol seront supprimés dans "+duration(left)+" !");
        if(left>0)return;
        reset();
        long total=0;
        for(World world:Bukkit.getWorlds()){
            for(Item item:world.getEntitiesByClass(Item.class)){
                if(!item.isValid())continue;
                int amount=item.getItemStack().getAmount();
                item.remove();
                total+=amount;
            }
        }
        announce("§aNettoyage terminé • Objets supprimés : "+total+".");
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String alias,String[] args){
        String action=args.length==0?"status":args[0].toLowerCase(Locale.ROOT);
        if(action.equals("status")){
            String next=automatic||manual?"dans "+remaining()+" s":"désactivé";
            sender.sendMessage(PREFIX+"Nettoyage global "+next+" • TPS sur 1 min : "+String.format(Locale.ROOT,"%.1f",Math.min(20,Bukkit.getTPS()[0])));
        }else if(action.equals("help")){
            sender.sendMessage(PREFIX+"§aFClearLag §7• §fCommandes pour tous");
            sender.sendMessage("§a/fcl help §7— Afficher toutes les commandes.");
            sender.sendMessage("§a/fcl §7ou §a/fcl status §7— Voir le délai et les TPS.");
            sender.sendMessage("§6Administration §7• "+(admin(sender)?"§aAccès autorisé":"§cAccès réservé"));
            sender.sendMessage("§e/fcl clear §7— Supprimer les objets au sol après 10 s.");
            sender.sendMessage("§e/fcl cancel §7— Annuler le passage prévu et relancer le cycle si actif.");
            sender.sendMessage("§e/fcl reload §7— Relire config.yml et réinitialiser le délai.");
            sender.sendMessage("§7Alias de /fcl §f/clearlag §7et §f/fclearlag");
            sender.sendMessage("§7Cycle automatique de 10 min • Tous les objets au sol des zones chargées.");
        }else if(!admin(sender))sender.sendMessage(PREFIX+"Permission requise.");
        else switch(action){
            case "clear" -> {
                if(manual||(automatic&&remaining()<=10))sender.sendMessage(PREFIX+"Nettoyage déjà imminent.");
                else {
                    manual=true;
                    due=System.nanoTime()+10_000_000_000L;
                    previous=10;
                    announce("§eTous les objets au sol seront supprimés dans 10 s !");
                }
            }
            case "cancel" -> {
                if(!manual&&!automatic)sender.sendMessage(PREFIX+"Aucun nettoyage prévu.");
                else{reset();announce("Nettoyage annulé."+(automatic?" Prochain passage dans 10 minutes.":""));}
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
