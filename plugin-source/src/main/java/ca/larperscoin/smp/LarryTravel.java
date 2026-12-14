package ca.larperscoin.smp;

import java.util.*;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/** Shared /bed and /spawn warmup. Does not intercept other commands. */
final class LarryTravel implements Listener {
    private final LarpersCoin plugin;
    private final NamespacedKey combatUntil;
    private final Map<UUID,UUID> pending=new HashMap<>();
    LarryTravel(LarpersCoin plugin){
        this.plugin=plugin;
        combatUntil=new NamespacedKey(plugin,"pvp_travel_until");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,()->{
            if(plugin.getConfig().getBoolean("network.auth-only",false))return;
            for(Player p:Bukkit.getOnlinePlayers()){
                long left=seconds(p);
                if(left>0&&plugin.authenticatedPlayer(p))
                    p.sendActionBar(Component.text("Tu es en PvP : "+left+" s restantes",NamedTextColor.RED));
            }
        },20L,20L);
    }
    long seconds(Player p){
        return CombatPolicy.secondsLeft(System.currentTimeMillis(),p.getPersistentDataContainer().getOrDefault(combatUntil,PersistentDataType.LONG,0L));
    }
    boolean inCombat(Player p){return seconds(p)>0;}
    boolean blocked(Player p){
        long left=seconds(p);
        if(left==0)return false;
        p.sendMessage(ChatColor.RED+"Tu es en PvP ! Attends "+left+" seconde(s) avant d'utiliser /bed ou /spawn.");
        return true;
    }
    private boolean eligible(Player p){
        return plugin.authenticatedPlayer(p)&&!p.isDead()&&p.getGameMode()==GameMode.SURVIVAL&&!plugin.getConfig().getBoolean("network.auth-only",false);
    }
    private void tag(Player p,long until){
        p.getPersistentDataContainer().set(combatUntil,PersistentDataType.LONG,until);
        if(pending.remove(p.getUniqueId())!=null)
            p.sendMessage(ChatColor.RED+"Téléportation annulée : tu es en PvP !");
        p.sendActionBar(Component.text("Tu es en PvP : 20 s restantes",NamedTextColor.RED));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void pvp(EntityDamageByEntityEvent event){
        if(plugin.getConfig().getBoolean("network.auth-only",false)||!(event.getEntity() instanceof Player victim)||event.getDamage()<=0)return;
        Player attacker=null;
        if(event.getDamageSource().getCausingEntity() instanceof Player p)attacker=p;
        else if(event.getDamager() instanceof Player p)attacker=p;
        else if(event.getDamager() instanceof Projectile shot&&shot.getShooter() instanceof Player p)attacker=p;
        if(attacker==null||attacker.getUniqueId().equals(victim.getUniqueId()))return;
        long until=CombatPolicy.until(System.currentTimeMillis());
        tag(attacker,until);tag(victim,until);
    }
    boolean bed(Player p){
        // Use Minecraft's validated respawn destination; never create or move a bed.
        return start(p,p::getRespawnLocation,loc->loc!=null&&loc.getWorld()!=null&&loc.getWorld().getWorldBorder().isInside(loc),
            "Tu n'as pas de lit ou de point de réapparition valide. Dors dans un lit.");
    }
    boolean start(Player p,Supplier<Location> target,Predicate<Location> safe,String invalid){
        if(blocked(p))return true;
        if(!eligible(p)){p.sendMessage("Téléportation réservée au mode survie authentifié.");return true;}
        if(pending.containsKey(p.getUniqueId())){p.sendMessage("Téléportation déjà en cours.");return true;}
        Location destination=target.get();
        if(destination==null||!safe.test(destination)){p.sendMessage(invalid);return true;}
        UUID token=UUID.randomUUID();
        pending.put(p.getUniqueId(),token);
        Location start=p.getLocation().clone();
        p.sendMessage("Téléportation dans 5 secondes. Ne bouge pas.");
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            if(!pending.remove(p.getUniqueId(),token))return;
            if(!eligible(p))return;
            if(blocked(p))return;
            if(p.getWorld()!=start.getWorld()||p.getLocation().distanceSquared(start)>0.25){
                p.sendMessage("Téléportation annulée : déplacement.");return;
            }
            Location fresh=target.get();
            if(fresh==null||!safe.test(fresh)||!p.teleport(fresh,PlayerTeleportEvent.TeleportCause.PLUGIN)){
                p.sendMessage("Téléportation impossible : destination indisponible ou dangereuse.");
            }
        },100L);
        return true;
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void damage(EntityDamageEvent event){
        if(event.getEntity() instanceof Player p&&event.getDamage()>0&&pending.remove(p.getUniqueId())!=null)
            p.sendMessage("Téléportation annulée : dégâts reçus.");
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void move(PlayerMoveEvent e){
        if(e.getTo()==null)return;
        Location from=e.getFrom(),to=e.getTo();
        if(from.getWorld()!=to.getWorld()||from.getBlockX()!=to.getBlockX()||from.getBlockY()!=to.getBlockY()||from.getBlockZ()!=to.getBlockZ()){
            if(pending.remove(e.getPlayer().getUniqueId())!=null)e.getPlayer().sendMessage("Téléportation annulée : déplacement.");
        }
    }
    @EventHandler public void quit(PlayerQuitEvent e){pending.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void death(PlayerDeathEvent e){pending.remove(e.getEntity().getUniqueId());}
}
