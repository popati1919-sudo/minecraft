package ca.larrysmp.rituel;

import ca.larperscoin.smp.LarpersCoin;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class LarryRituel extends JavaPlugin implements Listener {
    private static final int X=-43,Y=71,Z=-66;
    private static final String GATE="gate", TEMP="draft", PRICE="1 000 000 000";
    private static final BlockFace[] SIDES={BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST};
    private LarpersCoin core;
    private NamespacedKey key;
    private String world;
    private record Confirm(Location at,long time){}
    private final Map<UUID,Confirm> confirmations=new HashMap<>();
    private final Map<UUID,Confirm> removals=new HashMap<>();
    private final Map<UUID,Long> selecting=new HashMap<>();
    private Player guest;
    private Location back,anchor;
    private Block draft;
    private int ticks;
    private boolean moving;

    @Override public void onEnable(){
        core=(LarpersCoin)Bukkit.getPluginManager().getPlugin("LarpersCoin");
        world=core.getConfig().getString("smp-spawn.survival-world","world");
        key=new NamespacedKey(this,"owner");
        core.registerRitualZone(this::room);
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskTimer(this,this::tick,1,1);
    }
    @Override public void onDisable(){
        if(guest!=null)finish("§eRituel interrompu.",true);
        if(core!=null)core.registerRitualZone(null);
    }
    private boolean room(Location l){
        return l.getWorld()!=null&&world.equals(l.getWorld().getName())&&Math.abs(l.getBlockX()-X)<=3
            &&Math.abs(l.getBlockZ()-Z)<=3&&l.getBlockY()>=Y-1&&l.getBlockY()<=Y+3;
    }
    private String tag(Block b){
        if(!b.getType().name().endsWith("_SIGN")||!(b.getState() instanceof Sign s))return "";
        return s.getPersistentDataContainer().getOrDefault(key,PersistentDataType.STRING,"");
    }
    private boolean mark(Sign s,String value){
        s.getPersistentDataContainer().set(key,PersistentDataType.STRING,value);
        return s.update(false,false);
    }
    @Override public boolean onCommand(CommandSender sender,Command c,String alias,String[] args){
        if(!(sender instanceof Player p))return true;
        if(args.length==1&&args[0].equalsIgnoreCase("annuler")&&selecting.remove(p.getUniqueId())!=null){
            p.sendMessage("§eSélection annulée.");return true;
        }
        if(args.length==1&&args[0].equalsIgnoreCase("annuler")&&p==guest){
            finish("§eRituel annulé sans frais.",true);return true;
        }
        if(args.length!=1||!args[0].equalsIgnoreCase("installer")||!core.isLpcAdmin(p)){
            p.sendMessage("§6/rituel annuler §7— quitter le rituel avant validation.");return true;
        }
        selecting.remove(p.getUniqueId());
        if(p==guest){p.sendMessage("§cTermine d’abord le rituel.");return true;}
        Block b=p.getTargetBlockExact(6);
        if(b==null||!(b.getState() instanceof Sign)){
            select(p,"Aucun panneau ciblé.");
        }else install(p,b,false);
        return true;
    }
    private void select(Player p,String reason){
        selecting.put(p.getUniqueId(),System.nanoTime());
        p.sendMessage("§e"+reason+" Fais un clic droit sur le panneau vide dans les 30 s pour l’activer. /rituel annuler pour quitter.");
    }
    private static boolean inside(int x,int y,int z){
        return x>=X-2&&x<=X+2&&z>=Z-2&&z<=Z+2&&y>=Y&&y<=Y+2;
    }
    private void install(Player p,Block b,boolean clicked){
        if(!core.isLpcAdmin(p)||p==guest)return;
        if(!world.equals(b.getWorld().getName())){p.sendMessage("§cInstalle le panneau dans le monde "+world+".");return;}
        if(!(b.getState() instanceof Sign sign)){p.sendMessage("§cCe bloc n’est pas un panneau.");return;}
        String id=tag(b);
        if(GATE.equals(id)){p.sendMessage("§aCe panneau est déjà actif.");return;}
        if(!id.isEmpty()){p.sendMessage("§cPanneau personnel ou réservé.");return;}
        if(inside(b.getX(),b.getY(),b.getZ())){
            p.sendMessage("§cPanneau dans la salle. Place-le hors de la zone X -45 à -41, Y 71 à 73, Z -68 à -64.");return;
        }
        if(sign.isWaxed()){p.sendMessage("§cCe panneau est ciré. Utilise un nouveau panneau.");return;}
        for(Side side:Side.values())for(String line:sign.getSide(side).getLines())
            if(!line.isBlank()){p.sendMessage("§cEfface le texte "+(side==Side.FRONT?"au recto":"au verso")+" du panneau.");return;}
        if(!clicked&&!core.protectedSpawn(b.getLocation())){
            select(p,"Panneau hors du rayon interne de Larry SMP.");return;
        }
        for(Side side:Side.values()){
            var face=sign.getSide(side);
            face.setLine(0,"§6§lRITUEL");
            face.setLine(1,PRICE);
            face.setLine(2,"Larry Coins");
            face.setLine(3,"§2Clic droit");
            face.setGlowingText(true);
        }
        sign.setWaxed(true);
        p.sendMessage(mark(sign,GATE)?"§aPanneau du rituel activé.":"§cInstallation impossible.");
    }
    private boolean slot(Block b,BlockFace face){
        if(!room(b.getLocation())||b.getY()<Y||b.getY()>Y+2||!b.getType().isAir())return false;
        int dx=b.getX()-X,dz=b.getZ()-Z;
        return Math.max(Math.abs(dx),Math.abs(dz))==2 && dx*face.getModX()+dz*face.getModZ()==-2
            &&b.getRelative(face.getOppositeFace()).getType().isOccluding();
    }
    private boolean available(World w){
        for(BlockFace face:SIDES)for(int i=-2;i<=2;i++)for(int y=Y;y<=Y+2;y++){
            Block b=w.getBlockAt(X-2*face.getModX()+i*face.getModZ(),y,Z-2*face.getModZ()+i*face.getModX());
            if(TEMP.equals(tag(b)))b.setType(Material.AIR,false);
            if(slot(b,face))return true;
        }
        return false;
    }
    private void enter(Player p,Block gate){
        if(guest!=null){p.sendMessage("§eLa salle est occupée.");return;}
        if(!core.ritualReady(p)||!core.canBuyRitual(p)){
            p.sendMessage("§cIl faut être en survie et posséder "+PRICE+" Larry Coins.");return;
        }
        long now=System.nanoTime();
        Confirm first=confirmations.get(p.getUniqueId());
        if(first==null||!first.at().equals(gate.getLocation())||now-first.time()>10_000_000_000L){
            confirmations.put(p.getUniqueId(),new Confirm(gate.getLocation(),now));
            p.sendMessage("§6Un panneau coûte "+PRICE+" Larry Coins. §eRefais un clic droit dans les 10 s pour confirmer. Débit à la validation du texte.");return;
        }
        if(now-first.time()<400_000_000L)return;
        confirmations.remove(p.getUniqueId());
        if(!core.ritualTravel(p))return;
        if(p.isInsideVehicle()||p.isGliding()||p.isFlying()){p.sendMessage("§ePose-toi au sol avant le rituel.");return;}
        World w=gate.getWorld();
        Location center=new Location(w,X+.5,Y,Z+.5,-90,0);
        if(!w.getBlockAt(X,Y-1,Z).getType().isOccluding()||!available(w)){
            p.sendMessage("§cSalle pleine ou support manquant. Aucun débit.");return;
        }
        for(int i=0;i<3;i++)if(!w.getBlockAt(X,Y+i,Z).getType().isAir()){
            p.sendMessage("§cLe centre doit être libre sur trois blocs.");return;
        }
        back=p.getLocation();
        if(!p.teleport(center)){p.sendMessage("§cTéléportation refusée. Aucun débit.");return;}
        guest=p;anchor=center;ticks=0;
        p.sendTitle("§6Le serment","§fLa salle des fondateurs",10,45,10);
        p.sendMessage("§e/rituel annuler pour repartir sans frais. Deux minutes pour choisir.");
    }
    private void tick(){
        Player p=guest;
        if(p==null)return;
        if(!core.ritualReady(p)||p.getWorld()!=anchor.getWorld()||p.getLocation().distanceSquared(anchor)>3||++ticks>=2400){
            finish("§eRituel interrompu sans frais.",p.isOnline()&&!p.isDead());return;
        }
        if(ticks<=80&&ticks%2==0){
            double t=ticks/80.0;
            Location at=anchor.clone().add(0,.9*Math.sin(Math.PI*t),0);
            at.setYaw(p.getLocation().getYaw());at.setPitch(p.getLocation().getPitch());
            moving=true;
            try{if(!p.teleport(at)){finish("§cAscension interrompue.",true);return;}}finally{moving=false;}
            p.setFallDistance(0);
            for(int k=0;k<2;k++){
                double a=t*4*Math.PI+k*Math.PI;
                p.getWorld().spawnParticle(Particle.END_ROD,anchor.clone().add(Math.cos(a)*1.35,t*2.7,Math.sin(a)*1.35),2,.03,.03,.03,0);
            }
            if(ticks%20==0)p.playSound(at,Sound.BLOCK_AMETHYST_BLOCK_CHIME,1f,.6f+(float)t);
            if(ticks==80){
                p.sendTitle("§6À toi d'écrire","§fClic droit sur un mur libre",5,50,10);
                p.sendMessage("§eVise un bloc du mur. Le panneau est fourni. Le texte validé coûte "+PRICE+" Larry Coins.");
            }
        }
    }
    private void finish(String message,boolean returnPlayer){
        Player p=guest;guest=null;
        if(draft!=null&&TEMP.equals(tag(draft)))draft.setType(Material.AIR,false);
        draft=null;
        if(returnPlayer){p.setFallDistance(0);p.teleport(back);}
        p.sendMessage(message);
    }
    @EventHandler(ignoreCancelled=true) public void move(PlayerMoveEvent e){
        if(e.getPlayer()!=guest||moving||e instanceof PlayerTeleportEvent||e.getTo()==null)return;
        Location to=e.getTo(),from=e.getFrom();
        if(from.distanceSquared(to)>0)e.setTo(from.clone().setDirection(to.getDirection()));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent e){
        if(e.getPlayer()==guest&&!moving)finish("§eRituel interrompu sans frais.",false);
    }
    @EventHandler public void quit(PlayerQuitEvent e){
        selecting.remove(e.getPlayer().getUniqueId());
        removals.remove(e.getPlayer().getUniqueId());
        confirmations.remove(e.getPlayer().getUniqueId());
        if(e.getPlayer()==guest)finish("Rituel annulé.",true);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void click(PlayerInteractEvent e){
        Block b=e.getClickedBlock();
        Player p=e.getPlayer();
        if(b==null)return;
        if(e.getAction()==Action.RIGHT_CLICK_BLOCK&&e.getHand()==EquipmentSlot.HAND
                &&selecting.containsKey(p.getUniqueId())&&b.getState() instanceof Sign){
            long start=selecting.remove(p.getUniqueId());
            if(System.nanoTime()-start<=30_000_000_000L&&core.isLpcAdmin(p)){
                e.setCancelled(true);
                install(p,b,true);
                return;
            }
        }
        String id=tag(b);
        if(id.isEmpty()&&!core.protectedSpawn(b.getLocation())&&p!=guest)return;
        if(!id.isEmpty()||!core.isLpcAdmin(p)||p==guest)e.setCancelled(true);
        if(e.getHand()!=EquipmentSlot.HAND||e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        if(!p.getWorld().equals(b.getWorld())||b.getLocation().add(.5,.5,.5).distanceSquared(p.getEyeLocation())>36)return;
        if(GATE.equals(id)&&world.equals(b.getWorld().getName())){enter(p,b);return;}
        if(p==guest&&ticks>=80){
            if(draft!=null){
                if(b.equals(draft)&&TEMP.equals(id))p.openSign((Sign)b.getState(),Side.FRONT);
                return;
            }
            BlockFace face=e.getBlockFace();
            Block at=b.getRelative(face);
            if(!Arrays.asList(SIDES).contains(face)||!slot(at,face)||!id.isEmpty()){
                p.sendMessage("§eChoisis une place libre sur le mur.");return;
            }
            WallSign data=(WallSign)Material.OAK_WALL_SIGN.createBlockData();
            data.setFacing(face);
            at.setBlockData(data,false);
            if(!(at.getState() instanceof Sign sign)||!mark(sign,TEMP)){
                at.setType(Material.AIR,false);return;
            }
            draft=at;
            Bukkit.getScheduler().runTask(this,()->{
                if(guest==p&&at.equals(draft)&&TEMP.equals(tag(at)))p.openSign((Sign)at.getState(),Side.FRONT);
            });
        }else if(guest!=p&&p.getUniqueId().toString().equals(id)&&core.ritualReady(p)){
            p.openSign((Sign)b.getState(),Side.FRONT);
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void write(SignChangeEvent e){
        Block b=e.getBlock();
        Player p=e.getPlayer();
        String id=tag(b);
        if(id.isEmpty()){
            if(core.protectedSpawn(b.getLocation())&&!core.isLpcAdmin(p))e.setCancelled(true);
            return;
        }
        boolean purchase=TEMP.equals(id)&&p==guest&&b.equals(draft)&&ticks>=80;
        if(!core.ritualReady(p)||e.getSide()!=Side.FRONT||(!purchase&&!id.equals(p.getUniqueId().toString()))){
            e.setCancelled(true);return;
        }
        if(!purchase)return;
        if(Arrays.stream(e.getLines()).allMatch(String::isBlank)){
            e.setCancelled(true);
            p.sendMessage("§eTexte vide. Clique sur le panneau pour réessayer ou /rituel annuler.");return;
        }
        Sign sign=(Sign)b.getState();
        for(int i=0;i<4;i++)sign.getSide(Side.FRONT).setLine(i,e.getLine(i));
        e.setCancelled(true);
        if(!mark(sign,p.getUniqueId().toString())||!core.buyRitual(p)){
            if(b.getState() instanceof Sign)b.setType(Material.AIR,false);
            finish("§cPaiement impossible. Aucun débit.",true);return;
        }
        draft=null;
        p.playSound(p.getLocation(),Sound.UI_TOAST_CHALLENGE_COMPLETE,.7f,1f);
        finish("§6Ton panneau est inscrit. §f"+PRICE+" Larry Coins débités. Clic droit pour modifier ton texte.",true);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void damage(BlockBreakEvent e){
        Block b=e.getBlock();
        String id=tag(b);
        if(!id.isEmpty()){
            e.setCancelled(true);
            Player p=e.getPlayer();
            if(GATE.equals(id)&&core.isLpcAdmin(p)&&p.isSneaking())b.setType(Material.AIR,false);
            else if(id.equals(p.getUniqueId().toString())&&core.ritualReady(p)&&p.isSneaking()){
                long now=System.nanoTime();
                Confirm last=removals.remove(p.getUniqueId());
                if(last==null||!last.at().equals(b.getLocation())||now-last.time()>8_000_000_000L){
                    removals.put(p.getUniqueId(),new Confirm(b.getLocation(),now));
                    p.sendMessage("§cRetrait définitif sans remboursement ! Recommence accroupi dans les 8 s pour confirmer.");
                    return;
                }
                b.setType(Material.AIR,false);
                p.sendMessage("§ePanneau retiré sans remboursement.");
            }
        }
        for(BlockFace face:SIDES)if(!tag(b.getRelative(face)).isEmpty())e.setCancelled(true);
        if(!tag(b.getRelative(BlockFace.UP)).isEmpty()||!tag(b.getRelative(BlockFace.DOWN)).isEmpty())e.setCancelled(true);
    }
    @EventHandler public void burn(BlockBurnEvent e){if(room(e.getBlock().getLocation())||!tag(e.getBlock()).isEmpty())e.setCancelled(true);}
    @EventHandler public void change(EntityChangeBlockEvent e){if(room(e.getBlock().getLocation()))e.setCancelled(true);}
    @EventHandler public void hurt(EntityDamageEvent e){if(e.getEntity()==guest)e.setCancelled(true);}
    @EventHandler public void interact(PlayerInteractEntityEvent e){
        if(!core.isLpcAdmin(e.getPlayer())&&core.protectedSpawn(e.getRightClicked().getLocation()))e.setCancelled(true);
    }
}
