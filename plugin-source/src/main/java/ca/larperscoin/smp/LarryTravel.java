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
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;

/** PvP combat lock and shared /bed and /spawn warmup. */
final class LarryTravel implements Listener {
    private final LarpersCoin plugin;
    private final NamespacedKey combatUntil, travelCooldownUntil;
    private final Map<UUID,UUID> pending=new HashMap<>();
    private final Map<UUID,BossBar> bars=new HashMap<>();
    LarryTravel(LarpersCoin plugin){
        this.plugin=plugin;
        combatUntil=new NamespacedKey(plugin,"pvp_travel_until");
        travelCooldownUntil=new NamespacedKey(plugin,"travel_cooldown_until");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,()->{
            if(plugin.getConfig().getBoolean("network.auth-only",false))return;
            long now=System.currentTimeMillis();
            for(Player p:Bukkit.getOnlinePlayers())updateBar(p,now);
        },1L,2L);
    }
    private boolean onSmp(){return !plugin.getConfig().getBoolean("network.auth-only",false);}
    private long expires(Player p){
        return p.getPersistentDataContainer().getOrDefault(combatUntil,PersistentDataType.LONG,0L);
    }
    boolean inCombat(Player p){return onSmp()&&CombatPolicy.secondsLeft(System.currentTimeMillis(),expires(p))>0;}
    private void removeBar(Player p){
        BossBar bar=bars.remove(p.getUniqueId());
        if(bar!=null)bar.removeAll();
    }
    private void clearCombat(Player p){
        p.getPersistentDataContainer().remove(combatUntil);
        removeBar(p);
    }
    private void updateBar(Player p,long now){
        long until=expires(p);
        if(p.isDead()||until<=now){
            if(until!=0)clearCombat(p);else removeBar(p);
            return;
        }
        BossBar bar=bars.computeIfAbsent(p.getUniqueId(),id->{
            BossBar created=Bukkit.createBossBar("Tu es en PvP",BarColor.RED,BarStyle.SOLID);
            created.addPlayer(p);return created;
        });
        bar.setProgress(CombatPolicy.progress(now,until));
    }
    boolean blocked(Player p){
        if(!inCombat(p))return false;
        p.sendMessage(ChatColor.RED+"Tu es en PvP");
        return true;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void command(PlayerCommandPreprocessEvent event){
        if(inCombat(event.getPlayer())){
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED+"Tu es en PvP");
        }
    }
    void shutdown(){
        for(BossBar bar:bars.values())bar.removeAll();
        bars.clear();pending.clear();
    }
    private boolean coolingDown(Player p){
        long until=p.getPersistentDataContainer().getOrDefault(travelCooldownUntil,PersistentDataType.LONG,0L);
        long left=CombatPolicy.secondsLeft(System.currentTimeMillis(),until);
        if(left==0)return false;
        p.sendMessage(ChatColor.RED+"Attends "+left+" seconde(s) avant de réutiliser /bed ou /spawn.");
        return true;
    }
    private boolean eligible(Player p){
        return plugin.authenticatedPlayer(p)&&!p.isDead()&&p.getGameMode()==GameMode.SURVIVAL&&!plugin.getConfig().getBoolean("network.auth-only",false);
    }
    private void tag(Player p,long until){
        p.getPersistentDataContainer().set(combatUntil,PersistentDataType.LONG,until);
        pending.remove(p.getUniqueId());
        updateBar(p,System.currentTimeMillis());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void pvp(EntityDamageEvent event){
        if(!onSmp()||!(event.getEntity() instanceof Player victim)||event.getDamage()<=0||victim.isDead())return;
        Player attacker=null;
        if(event.getDamageSource().getCausingEntity() instanceof Player p)attacker=p;
        else if(event instanceof EntityDamageByEntityEvent byEntity){
            if(byEntity.getDamager() instanceof Player p)attacker=p;
            else if(byEntity.getDamager() instanceof Projectile shot&&shot.getShooter() instanceof Player p)attacker=p;
        }
        if(attacker==null||attacker.getUniqueId().equals(victim.getUniqueId()))return;
        long until=CombatPolicy.until(System.currentTimeMillis());
        if(attacker.isOnline()&&!attacker.isDead())tag(attacker,until);
        tag(victim,until);
    }
    private Location validBedDestination(Player p){
        // Inspect the recorded respawn block, not the adjacent safe landing position.
        Location recorded=p.getRespawnLocation(false);
        if(recorded==null||recorded.getWorld()==null)return null;
        if(!(recorded.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Bed))return null;
        // Let Paper validate the actual bed and resolve a safe landing position.
        return p.getRespawnLocation(true);
    }
    boolean bed(Player p){
        return start(p,()->validBedDestination(p),loc->loc!=null&&loc.getWorld()!=null&&loc.getWorld().getWorldBorder().isInside(loc),
            "Tu n'as pas de lit valide. Enregistre ton point de réapparition dans un lit.");
    }
    boolean start(Player p,Supplier<Location> target,Predicate<Location> safe,String invalid){
        if(blocked(p))return true;
        if(!eligible(p)){p.sendMessage("Téléportation réservée au mode survie authentifié.");return true;}
        if(coolingDown(p))return true;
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
            if(blocked(p)||coolingDown(p))return;
            if(p.getWorld()!=start.getWorld()||p.getLocation().distanceSquared(start)>0.25){
                p.sendMessage("Téléportation annulée : déplacement.");return;
            }
            Location fresh=target.get();
            if(fresh==null||!safe.test(fresh)||!p.teleport(fresh,PlayerTeleportEvent.TeleportCause.PLUGIN)){
                p.sendMessage("Téléportation impossible : destination indisponible ou dangereuse.");
                return;
            }
            // Both commands share one saved cooldown, starting only after successful travel.
            p.getPersistentDataContainer().set(travelCooldownUntil,PersistentDataType.LONG,CombatPolicy.travelUntil(System.currentTimeMillis()));
            p.saveData();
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
    @EventHandler(priority=EventPriority.HIGHEST)
    public void quit(PlayerQuitEvent e){
        Player p=e.getPlayer();
        pending.remove(p.getUniqueId());
        boolean punish=inCombat(p)&&!p.isDead()&&!plugin.getServer().isStopping();
        removeBar(p);
        if(!punish)return;
        // Normal Minecraft death: no manual inventory removal or duplicated item drops.
        // Do this after normal quit handlers return outstanding trade items.
        p.setHealth(0);
        if(p.isDead()||p.getHealth()<=0)clearCombat(p);
        p.saveData();
        plugin.getLogger().info("Combat-log PvP : "+p.getName()+" sanctionné par une mort.");
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void death(PlayerDeathEvent e){
        pending.remove(e.getEntity().getUniqueId());
        clearCombat(e.getEntity());
    }
}
