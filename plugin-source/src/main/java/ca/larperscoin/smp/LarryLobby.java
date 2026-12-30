package ca.larperscoin.smp;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.generator.ChunkGenerator;
import java.util.Random;

/** A blockless authentication lobby, independent of the SMP world. */
final class LarryLobby implements Listener {
    static final String NAME="larry_auth_void";
    private final LarpersCoin plugin;
    private World world;
    LarryLobby(LarpersCoin plugin){this.plugin=plugin;Bukkit.getPluginManager().registerEvents(this,plugin);}
    void initialize(){
        for(Player p:Bukkit.getOnlinePlayers())isolate(p);
        world=Bukkit.getWorld(NAME);
        if(world==null)world=WorldCreator.name(NAME).generator(new ChunkGenerator(){
            @Override public ChunkData generateChunkData(World w,Random r,int x,int z,BiomeGrid biome){return createChunkData(w);}
            @Override public boolean shouldGenerateNoise(){return false;}
            @Override public boolean shouldGenerateSurface(){return false;}
            @Override public boolean shouldGenerateCaves(){return false;}
            @Override public boolean shouldGenerateDecorations(){return false;}
            @Override public boolean shouldGenerateMobs(){return false;}
            @Override public boolean shouldGenerateStructures(){return false;}
        }).generateStructures(false).createWorld();
        if(world==null)throw new IllegalStateException("Lobby void indisponible");
        world.setSpawnLocation(0,120,0);
        world.setGameRule(GameRule.DO_MOB_SPAWNING,false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE,false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE,false);
        world.setTime(6000);
        Bukkit.getScheduler().runTaskTimer(plugin,()->{
            for(Player p:Bukkit.getOnlinePlayers()){
                if(p.getWorld()!=world)continue;
                if(p.getLocation().getY()<80||p.getLocation().getY()>180||Math.abs(p.getLocation().getX())>48||Math.abs(p.getLocation().getZ())>48)floatAtCenter(p);
                if(!p.getAllowFlight())p.setAllowFlight(true);
                if(!p.isFlying())p.setFlying(true);
                p.setFallDistance(0);
            }
        },1L,5L);
    }
    private void isolate(Player player){
        for(Player other:Bukkit.getOnlinePlayers()){
            if(other.equals(player))continue;
            player.hidePlayer(plugin,other);
            other.hidePlayer(plugin,player);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void join(PlayerJoinEvent event){
        isolate(event.getPlayer());
        event.setJoinMessage(null);
    }
    @EventHandler public void quit(PlayerQuitEvent event){event.setQuitMessage(null);}
    Location center(){return new Location(world,.5,120,.5,0,0);}
    void floatAtCenter(Player p){
        if(world==null)return;
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(true);
        p.teleport(center());
        p.setFlying(true);
        p.setFallDistance(0);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void damage(EntityDamageEvent e){if(e.getEntity() instanceof Player&&e.getEntity().getWorld()==world)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void flight(PlayerToggleFlightEvent e){if(e.getPlayer().getWorld()==world&&!e.isFlying())e.setCancelled(true);}
    @EventHandler public void respawn(PlayerRespawnEvent e){if(world!=null){e.setRespawnLocation(center());Bukkit.getScheduler().runTask(plugin,()->{if(e.getPlayer().isOnline())floatAtCenter(e.getPlayer());});}}
}
