package ca.larperscoin.smp;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;

/** Only explicit owner requests, never natural spawns, dispensers or spawners. */
final class OwnerMobs implements Listener {
    private final LarpersCoin core;
    private UUID requested;
    OwnerMobs(LarpersCoin core){this.core=core;}

    private boolean owner(Player p){
        return core.authenticatedPlayer(p)&&p.hasPermission("group.owner")
            &&!p.isDead()&&p.getGameMode()!=GameMode.SPECTATOR;
    }

    private static Class<? extends Mob> mob(String name){
        String id=name.toLowerCase(Locale.ROOT);
        if(id.startsWith("minecraft:"))id=id.substring(10);
        if(!id.matches("[a-z0-9_]+"))return null;
        try{
            EntityType type=EntityType.valueOf(id.toUpperCase(Locale.ROOT));
            Class<?> kind=type.getEntityClass();
            return type.isSpawnable()&&kind!=null&&Mob.class.isAssignableFrom(kind)?kind.asSubclass(Mob.class):null;
        }catch(IllegalArgumentException ex){return null;}
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void egg(PlayerInteractEvent e){
        if(e.getAction()!=Action.RIGHT_CLICK_BLOCK||e.getClickedBlock()==null||e.getItem()==null
                ||e.getHand()!=EquipmentSlot.HAND)return;
        String name=e.getItem().getType().name();
        if(!name.endsWith("_SPAWN_EGG")||!owner(e.getPlayer()))return;
        var block=e.getClickedBlock();
        Location at=block.getRelative(e.getBlockFace()).getLocation().add(.5,0,.5);
        if(!core.protectedSpawn(block.getLocation())&&!core.protectedSpawn(at)
                &&e.useItemInHand()!=Event.Result.DENY&&e.useInteractedBlock()!=Event.Result.DENY)return;
        Class<? extends Mob> kind=mob(name.substring(0,name.length()-"_SPAWN_EGG".length()));
        if(kind==null)return;
        e.setCancelled(true);
        Player p=e.getPlayer();
        if(p.getGameMode()!=GameMode.CREATIVE&&p.getGameMode()!=GameMode.SURVIVAL)return;
        if(!at.getBlock().isPassable()||at.distanceSquared(p.getEyeLocation())>49)return;
        var stack=p.getInventory().getItemInMainHand();
        if(stack.getType()!=e.getItem().getType()||stack.getAmount()<1)return;
        if(spawn(p,at,kind,SpawnReason.SPAWNER_EGG)&&p.getGameMode()!=GameMode.CREATIVE){
            stack.setAmount(stack.getAmount()-1);
            p.getInventory().setItemInMainHand(stack);
        }
    }

    static double coord(String arg,double origin,boolean centered){
        boolean relative=arg.startsWith("~");
        if(relative)arg=arg.substring(1);
        double value=relative&&arg.isEmpty()?0:Double.parseDouble(arg);
        if(!Double.isFinite(value))throw new IllegalArgumentException();
        return relative?origin+value:value+(centered&&arg.matches("-?[0-9]+")?.5:0);
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void summon(PlayerCommandPreprocessEvent e){
        String[] args=e.getMessage().trim().split("\\s+",6);
        if(args.length!=2&&args.length!=5)return;
        if(!args[0].equalsIgnoreCase("/summon")&&!args[0].equalsIgnoreCase("/minecraft:summon"))return;
        Player p=e.getPlayer();
        if(!owner(p))return;
        Class<? extends Mob> kind=mob(args[1]);
        if(kind==null)return;
        Location at=p.getLocation();
        if(args.length==5){
            try{
                at.setX(coord(args[2],at.getX(),true));
                at.setY(coord(args[3],at.getY(),false));
                at.setZ(coord(args[4],at.getZ(),true));
            }catch(IllegalArgumentException bad){return;}
        }
        e.setCancelled(true);
        if(spawn(p,at,kind,SpawnReason.COMMAND))p.sendMessage("§aCréature invoquée.");
    }

    private boolean spawn(Player p,Location at,Class<? extends Mob> kind,SpawnReason reason){
        World world=at.getWorld();
        if(requested!=null||!world.getWorldBorder().isInside(at)||at.getY()<world.getMinHeight()
                ||at.getY()>=world.getMaxHeight()||!world.isChunkLoaded(at.getBlockX()>>4,at.getBlockZ()>>4)){
            p.sendMessage("§cChoisis une position chargée dans les limites du monde.");return false;
        }
        try{
            Mob m=world.spawn(at,kind,reason,entity->requested=entity.getUniqueId());
            if(m.isValid())return true;
            p.sendMessage("§cApparition refusée.");return false;
        }catch(IllegalArgumentException ex){
            p.sendMessage("§cImpossible de faire apparaître cette créature ici.");return false;
        }finally{requested=null;}
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void allowRequested(CreatureSpawnEvent e){
        if(requested!=null&&requested.equals(e.getEntity().getUniqueId())
                &&(e.getSpawnReason()==SpawnReason.SPAWNER_EGG||e.getSpawnReason()==SpawnReason.COMMAND))
            e.setCancelled(false);
    }
}
