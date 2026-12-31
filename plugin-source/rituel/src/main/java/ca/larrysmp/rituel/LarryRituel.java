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
    private int X=-43,Y=71,Z=-66;
    private double floorY=71;
    private static final String GATE="gate", TEMP="draft";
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
        X=getConfig().getInt("centre.x",X);
        Y=getConfig().getInt("centre.y",Y);
        Z=getConfig().getInt("centre.z",Z);
        floorY=Y;
        key=new NamespacedKey(this,"owner");
        saveDefaultConfig();
        try{core.getClass().getMethod("pactNumber",UUID.class);}
        catch(NoSuchMethodException ex){
            getLogger().severe("Installe LarpersCoin 1.0.20 avec LarryRituel 2.0.");
            Bukkit.getPluginManager().disablePlugin(this);return;
        }
        price=Math.clamp(getConfig().getLong("prix",1000000000L),1L,10000000000L);
        for(String raw:getConfig().getStringList("gates")){
            try{
                String[] a=raw.split(",");
                gates.add(new Location(Objects.requireNonNull(Bukkit.getWorld(world)),Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2])));
            }catch(RuntimeException ex){getLogger().warning("Coordonnées de panneau invalides.");}
        }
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
            &&Math.abs(l.getBlockZ()-Z)<=3&&l.getBlockY()>=Y-2&&l.getBlockY()<=Y+4;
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
        if(!core.ritualAuthenticated(p)){p.sendMessage("§cConnecte-toi avant de lancer cette commande.");return true;}
        if(extra(p,args))return true;
        if(args.length==1&&(core.isLpcAdmin(p)||owner(p))&&(args[0].equalsIgnoreCase("centre")||args[0].equalsIgnoreCase("diagnostic"))){
            if(guest!=null){p.sendMessage("§cAttends la fin du rituel.");return true;}
            if(!p.getWorld().getName().equals(world)){p.sendMessage("§cRejoins le monde "+world+".");return true;}
            int oldX=X,oldY=Y,oldZ=Z;
            double oldFloor=floorY;
            boolean set=args[0].equalsIgnoreCase("centre");
            if(set){
                Location l=p.getLocation();
                X=l.getBlockX();Y=(int)Math.ceil(l.getY()-0.01);Z=l.getBlockZ();
            }
            if(!checkRoom(p.getWorld(),p,true)){
                X=oldX;Y=oldY;Z=oldZ;floorY=oldFloor;
                if(set)p.sendMessage("§eAncien centre conservé.");
            }else if(set){
                getConfig().set("centre.x",X);getConfig().set("centre.y",Y);getConfig().set("centre.z",Z);
                saveConfig();
                p.sendMessage("§aCentre enregistré. Le panneau d'entrée reste actif.");
            }
            return true;
        }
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
    private boolean inside(int x,int y,int z){
        int base=(int)Math.ceil(floorY);
        return x>=X-2&&x<=X+2&&z>=Z-2&&z<=Z+2&&y>=base&&y<=base+2;
    }
    private void install(Player p,Block b,boolean clicked){
        if(!core.isLpcAdmin(p)||p==guest)return;
        if(!world.equals(b.getWorld().getName())){p.sendMessage("§cInstalle le panneau dans le monde "+world+".");return;}
        if(!(b.getState() instanceof Sign sign)){p.sendMessage("§cCe bloc n’est pas un panneau.");return;}
        String id=tag(b);
        if(GATE.equals(id)){p.sendMessage("§aCe panneau est déjà actif.");return;}
        if(!id.isEmpty()){p.sendMessage("§cPanneau personnel ou réservé.");return;}
        if(inside(b.getX(),b.getY(),b.getZ())){
            p.sendMessage("§cPlace ce panneau en dehors de la salle du rituel.");return;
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
            face.setLine(1,money(price));
            face.setLine(2,"Larry Coins");
            face.setLine(3,"§2Clic droit");
            face.setGlowingText(true);
        }
        sign.setWaxed(true);
        p.sendMessage(mark(sign,GATE)?"§aPanneau du rituel activé.":"§cInstallation impossible.");
        if(GATE.equals(tag(b)))gate(b);
    }
    private boolean slot(Block b,BlockFace face){
        if(!inside(b.getX(),b.getY(),b.getZ())||!b.getType().isAir())return false;
        int dx=b.getX()-X,dz=b.getZ()-Z;
        int radius=Math.max(Math.abs(dx),Math.abs(dz));
        if(radius<1||dx*face.getModX()+dz*face.getModZ()!=-radius)return false;
        Block wall=b.getRelative(face.getOppositeFace());
        if(!wall.getType().isSolid()||wall.getState() instanceof Sign)return false;
        WallSign data=(WallSign)Material.OAK_WALL_SIGN.createBlockData();
        data.setFacing(face);
        return data.isSupported(b.getLocation());
    }
    private int countSlots(World w){
        int count=0;
        for(int x=X-2;x<=X+2;x++)for(int z=Z-2;z<=Z+2;z++)for(int y=(int)Math.ceil(floorY);y<=Math.ceil(floorY)+2;y++){
            Block b=w.getBlockAt(x,y,z);
            if(TEMP.equals(tag(b)))b.setType(Material.AIR,false);
            for(BlockFace face:SIDES)if(slot(b,face)){count++;break;}
        }
        return count;
    }
    private boolean checkRoom(World w,Player p,boolean report){
        if(Y-2<w.getMinHeight()||Y+3>=w.getMaxHeight()){p.sendMessage("§cHauteur incorrecte. Aucun débit.");return false;}
        String pos=X+" "+Y+" "+Z;
        // Accept the feet coordinate, the floor block or a one-block offset.
        boolean floor=false;
        for(int y:new int[]{Y-1,Y,Y-2}){
            Block b=w.getBlockAt(X,y,Z);
            if(!b.getType().isSolid()||b.isPassable()||b.getState() instanceof Sign)continue;
            var box=b.getBoundingBox();
            if(box.getWidthX()<.61||box.getWidthZ()<.61||box.getMaxY()>y+1.001)continue;
            double top=box.getMaxY();
            boolean clear=true;
            for(int h=y+1;h<=Math.floor(top+2.74);h++){
                Block space=w.getBlockAt(X,h,Z);
                if(!space.isPassable()||space.isLiquid()||space.getType().name().contains("FIRE")){
                    clear=false;break;
                }
            }
            if(clear){floorY=top;floor=true;break;}
        }
        if(!floor){
            p.sendMessage("§cSol ou hauteur incorrecte au centre "+pos+". Laisse 3 blocs libres au-dessus du sol. Aucun débit.");return false;
        }
        int slots=countSlots(w);
        if(slots==0&&!checkingPreview){
            p.sendMessage("§cAucune place libre sur un mur autour de "+pos+". Vérifie le centre avec /rituel centre (admin). Aucun débit.");return false;
        }
        if(report)p.sendMessage("§aCentre "+X+" "+floorY+" "+Z+" • "+slots+" emplacements libres.");
        return true;
    }
    private void enter(Player p,Block gate){
        if(p==guest||queue.containsKey(p.getUniqueId())){p.sendMessage("§eTu participes déjà.");return;}
        gate(gate);
        if(!core.ritualReady(p)||!core.canBuyRitual(p,price)){
            p.sendMessage("§cIl faut être en survie et posséder "+money(price)+" Larry Coins.");return;
        }
        long now=System.nanoTime();
        Confirm first=confirmations.get(p.getUniqueId());
        if(first==null||!first.at().equals(gate.getLocation())||now-first.time()>10_000_000_000L){
            confirmations.put(p.getUniqueId(),new Confirm(gate.getLocation(),now));
            p.sendMessage("§6Un panneau coûte "+money(price)+" Larry Coins. §eRefais un clic droit dans les 10 s pour confirmer. Débit à la validation du texte.");return;
        }
        if(now-first.time()<400_000_000L)return;
        confirmations.remove(p.getUniqueId());
        if(guest!=null||!queue.isEmpty()){
            queue.put(p.getUniqueId(),gate.getLocation());
            p.sendMessage("§ePosition dans la file • "+queue.size()+" • reste près du panneau. /rituel annuler");
            return;
        }
        start(p,gate.getWorld(),false);
    }
    private void start(Player p,World w,boolean test){
        if(!test&&!core.canBuyRitual(p,price)){p.sendMessage("§eSolde ou mode de jeu incompatible. Aucun débit.");return;}
        if(!test&&!core.ritualTravel(p))return;
        if(p.isInsideVehicle()||p.isGliding()||p.isFlying()){p.sendMessage("§ePose-toi au sol avant le rituel.");return;}

        if(!test&&!checkRoom(w,p,false))return;
        if(test){checkingPreview=true;try{if(!checkRoom(w,p,true))return;}finally{checkingPreview=false;}}
        Location center=new Location(w,X+.5,floorY,Z+.5,-90,0);
        back=p.getLocation();
        if(!p.teleport(center)){p.sendMessage("§cTéléportation refusée. Aucun débit.");return;}
        guest=p;anchor=center;ticks=0;preview=test;prepare();
        p.sendTitle("§6Le serment","§fLa salle des fondateurs",10,45,10);
        p.sendMessage("§e/rituel annuler pour repartir sans frais. Deux minutes pour choisir.");
    }
    private static boolean inChamber(double dx,double dy,double dz){
        return Math.abs(dx)<=2.5&&Math.abs(dz)<=2.5&&dy>=-.5&&dy<=1.5;
    }
    private boolean present(Player p){
        Location l=p.getLocation();
        return l.getWorld()==anchor.getWorld()&&inChamber(l.getX()-anchor.getX(),l.getY()-anchor.getY(),l.getZ()-anchor.getZ());
    }
    private void tick(){
        Player p=guest;
        if(++pulse%15==0)for(Location l:gates)if(l.isChunkLoaded()&&GATE.equals(tag(l.getBlock())))
            l.getWorld().spawnParticle(Particle.END_ROD,l.clone().add(.5,.6,.5),2,.25,.15,.25,.005);
        if(p==null){
            if(queue.isEmpty())return;
            var first=queue.entrySet().iterator().next();
            var at=first.getValue();var next=Bukkit.getPlayer(first.getKey());
            queue.remove(first.getKey());
            if(next!=null){
                if(next.getWorld()==at.getWorld()&&next.getLocation().distanceSquared(at)<=100&&GATE.equals(tag(at.getBlock())))start(next,at.getWorld(),false);
                else next.sendMessage("§eTu as quitté la zone d’attente.");
            }
            return;
        }
        if(!p.isOnline()||p.isDead()){finish("§eJoueur indisponible. Aucun débit.",false);return;}
        if(!present(p)){finish("§eTu as quitté la salle du rituel. Aucun débit.",false);return;}
        if(preview?!owner(p):!core.ritualReady(p)){
            finish(p.getGameMode()!=GameMode.SURVIVAL?"§eLe rituel exige le mode survie. Aucun débit."
                :"§eSession Larry SMP indisponible ou mode surveillance actif. Aucun débit.",true);return;
        }
        if(++ticks>=3300){finish("§eLes deux minutes du rituel sont écoulées. Aucun débit.",true);return;}
        if(ticks<=900&&ticks%2==0){
            try{scene();}catch(RuntimeException ex){
                getLogger().log(java.util.logging.Level.WARNING,"Erreur pendant la scène",ex);
                if(guest!=null)finish("§cScène interrompue sans débit.",true);
            }
        }else if(ticks>900&&ticks%20==0&&draft==null)hints();
    }
    private void finish(String message,boolean returnPlayer){
        lights(-1);clearProps();candles.clear();
        Player p=guest;guest=null;preview=false;
        if(draft!=null&&TEMP.equals(tag(draft)))draft.setType(Material.AIR,false);
        draft=null;
        if(returnPlayer){p.setFallDistance(0);p.teleport(back);}
        p.sendMessage(message);
    }
    @EventHandler(ignoreCancelled=true) public void move(PlayerMoveEvent e){
        if(e.getPlayer()!=guest||moving||e instanceof PlayerTeleportEvent||e.getTo()==null)return;
        Location to=e.getTo(),from=e.getFrom();
        if(from.getWorld()!=to.getWorld()||!present(guest))return;
        // Keep the current server position while allowing the player to turn.
        if(from.distanceSquared(to)>0){
            Location fixed=guest.getLocation();
            fixed.setYaw(to.getYaw());
            fixed.setPitch(to.getPitch());
            e.setTo(fixed);
        }
    }
    // Check the actual position in tick(), not teleport events generated by movement corrections.
    @EventHandler public void quit(PlayerQuitEvent e){
        UUID quitter=e.getPlayer().getUniqueId();queue.remove(quitter);edits.remove(quitter);deletes.remove(quitter);menus.remove(quitter);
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
        if(p==guest&&ticks>=900&&!preview&&present(p)){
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
        Confirm edit=edits.remove(p.getUniqueId());
        if(edit!=null&&owner(p)&&edit.at().equals(b.getLocation())&&System.nanoTime()-edit.time()<120000000000L
            &&e.getSide()==Side.FRONT&&!GATE.equals(id)&&!TEMP.equals(id))return;
        if(id.isEmpty()){
            if(core.protectedSpawn(b.getLocation())&&!core.isLpcAdmin(p))e.setCancelled(true);
            return;
        }
        boolean purchase=TEMP.equals(id)&&p==guest&&b.equals(draft)&&ticks>=900&&!preview&&present(p);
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
        sign.getSide(Side.FRONT).setGlowingText(true);
        if(!mark(sign,p.getUniqueId().toString())||!core.buyRitual(p,price,receipt)){
            if(b.getState() instanceof Sign)b.setType(Material.AIR,false);
            finish("§cPaiement impossible. Aucun débit.",true);return;
        }
        draft=null;
        try{remember(b,p.getName());victory(p,b);}
        catch(RuntimeException ex){getLogger().log(java.util.logging.Level.WARNING,"Pacte payé mais annonce incomplète",ex);}
        finish("§6Ton panneau est inscrit. §f"+money(price)+" Larry Coins débités. Clic droit pour modifier ton texte.",false);
        core.returnFromPact(p);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void damage(BlockBreakEvent e){
        Block b=e.getBlock();
        String id=tag(b);
        if(id.isEmpty()&&room(b.getLocation())&&b.getState() instanceof Sign){e.setCancelled(true);return;}
        if(!id.isEmpty()){
            e.setCancelled(true);
            Player p=e.getPlayer();
            if(GATE.equals(id)&&core.isLpcAdmin(p)&&p.isSneaking())archive(p,b);
            else if(id.equals(p.getUniqueId().toString())&&core.ritualReady(p)&&p.isSneaking()){
                long now=System.nanoTime();
                Confirm last=removals.remove(p.getUniqueId());
                if(last==null||!last.at().equals(b.getLocation())||now-last.time()>8_000_000_000L){
                    removals.put(p.getUniqueId(),new Confirm(b.getLocation(),now));
                    p.sendMessage("§cRetrait définitif sans remboursement ! Recommence accroupi dans les 8 s pour confirmer.");
                    return;
                }
                archive(p,b);
            }
        }
        for(BlockFace face:SIDES)if(!tag(b.getRelative(face)).isEmpty())e.setCancelled(true);
        if(!tag(b.getRelative(BlockFace.UP)).isEmpty()||!tag(b.getRelative(BlockFace.DOWN)).isEmpty())e.setCancelled(true);
    }
    @EventHandler public void burn(BlockBurnEvent e){if(room(e.getBlock().getLocation())||!tag(e.getBlock()).isEmpty())e.setCancelled(true);}
    @EventHandler public void change(EntityChangeBlockEvent e){if(room(e.getBlock().getLocation()))e.setCancelled(true);}
    @EventHandler public void hurt(EntityDamageEvent e){if(e.getEntity()==guest&&present(guest))e.setCancelled(true);}
    @EventHandler public void interact(PlayerInteractEntityEvent e){
        if(!core.isLpcAdmin(e.getPlayer())&&core.protectedSpawn(e.getRightClicked().getLocation()))e.setCancelled(true);
    }
    private boolean preview,checkingPreview;
    private long price;
    private UUID receipt;
    private final LinkedHashMap<UUID,Location> queue=new LinkedHashMap<>();
    private final List<Block> candles=new ArrayList<>();
    private final List<org.bukkit.entity.ItemDisplay> props=new ArrayList<>();
    private int pulse;
    private String money(long n){return String.format(Locale.US,"%,d",n).replace(',',' ');}
    private void prepare(){
        receipt=UUID.randomUUID();
        candles.clear();
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
            Block b=anchor.clone().add(x,0,z).getBlock();
            if(b.getBlockData() instanceof org.bukkit.block.data.type.Candle) candles.add(b);
        }
        lights(0);
    }
    private void lights(int amount){
        int i=0;
        for(Block b:candles){
            var data=b.getBlockData();
            if(amount>=0&&data instanceof org.bukkit.block.data.type.Candle candle)candle.setLit(i++<amount);
            guest.sendBlockChange(b.getLocation(),data);
        }
    }
    private void clearProps(){
        for(var display:props)display.remove();
        props.clear();
    }
    private void orbit(Material type,int count){
        clearProps();
        for(int i=0;i<count;i++){
            var display=anchor.getWorld().spawn(anchor,org.bukkit.entity.ItemDisplay.class,d->{
                d.setPersistent(false);
                d.setItemStack(new org.bukkit.inventory.ItemStack(type));
                d.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                d.setTeleportDuration(2);
            });
            props.add(display);
        }
    }
    private void dot(Particle kind,double x,double y,double z){
        guest.spawnParticle(kind,anchor.clone().add(x,y,z),1,0,0,0,0);
    }
    private void dust(double x,double y,double z,int rgb){
        guest.spawnParticle(Particle.DUST,anchor.clone().add(x,y,z),1,0,0,0,0,
            new Particle.DustOptions(Color.fromRGB(rgb),.85f));
    }
    private void tone(Sound sound,float pitch){guest.playSound(anchor,sound,.8f,pitch);}
    private void scene(){
        Player p=guest;
        int t=ticks;
        double tau=2*Math.PI;
        if(t==2){
            p.sendTitle("§4§lTU AS ÉTÉ CHOISI","§7Le pacte des milliardaires",15,70,25);
            if(!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.DARKNESS))
                p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.DARKNESS,120,0,false,false,false));
        }
        if(t<140){
            if(t% (t<60?30:t<100?20:10)==0)tone(Sound.ENTITY_WARDEN_HEARTBEAT,.7f+t/200f);
            if(t==100)tone(Sound.ENTITY_WARDEN_AMBIENT,.6f);
        }else if(t<340){
            if(t==140){orbit(Material.SKELETON_SKULL,4);p.sendTitle("§cL’invocation","§7Les gardiens s’éveillent",8,40,12);}
            if((t-140)%40==0){lights(1+(t-140)/40);tone(Sound.BLOCK_FIRE_AMBIENT,1);}
            for(int i=0;i<5;i++){
                double a=tau*i/5,b=a+tau*.4;
                for(int j=0;j<7;j++){
                    double f=j/7.;
                    dust(1.7*((1-f)*Math.cos(a)+f*Math.cos(b)),.08,1.7*((1-f)*Math.sin(a)+f*Math.sin(b)),0xc51935);
                    double u=tau*(7*i+j)/35;
                    dust(1.75*Math.cos(u),.1,1.75*Math.sin(u),0x860018);
                }
                dot(Particle.SOUL,1.4*Math.cos(a),((t+i*12)%60)/27.,1.4*Math.sin(a));
            }
        }else if(t<560){
            if(t==340){orbit(Material.GOLD_NUGGET,12);tone(Sound.BLOCK_BEACON_ACTIVATE,.7f);}
            if(t%10==0)p.sendTitle("§6"+money(price*(550-t)/210),"§eOffrande symbolique • aucun débit",0,12,0);
            double h=.88*Math.min(1,(t-340)/100.);
            for(int k=0;k<4;k++)for(int j=0;j<10;j++){
                double r=.15+j*.17;
                dust((k%2==0?1:-1)*r,(1-j*.1)*(h+1),(k<2?1:-1)*r,0xd89745);
            }
            if(t%20==0)tone(Sound.BLOCK_AMETHYST_BLOCK_CHIME,.6f+(t-340)/180f);
        }else if(t==560)clearProps();
        if(t>=600&&t<760){
            if(t==600){
                tone(Sound.ENTITY_LIGHTNING_BOLT_THUNDER,.9f);
                p.spawnParticle(Particle.FLASH,anchor.clone().add(0,1,0),1,Color.fromRGB(0xffe8ac));
                p.spawnParticle(Particle.EXPLOSION,anchor.clone().add(0,1,0),2);
                p.sendTitle("§6§lL’ASCENSION","§fLa salle se souviendra de toi",5,50,15);
            }
            if(t%30==0)for(int j=0;j<24;j++)dust(1.5+.15*Math.sin(j*2.3),j*.12,.4+.15*Math.sin(j),0xc4eaff);
            double yaw=Math.toRadians(p.getLocation().getYaw());
            for(int side:new int[]{-1,1})for(int j=1;j<=22;j++){
                double a=j/22.,r=side*(.22+a*1.48);
                dust(r*Math.cos(yaw)+.38*Math.sin(yaw),1.7+Math.sin(a*2.3)+.12*Math.sin(t*.09)-.3*(j%3),
                    r*Math.sin(yaw)-.38*Math.cos(yaw),j%2==0?0xffbd38:0xfff1ce);
            }
            for(int j=0;j<24;j++){
                double a=j*tau/24+t*.04;
                dust(.4*Math.cos(a),2.72+(j%3==0?.15:0),.4*Math.sin(a),0xffc21c);
                double radius=(t-600)%50*.04;
                dot(Particle.END_ROD,radius*Math.cos(a),.16,radius*Math.sin(a));
            }
        }
        for(int i=0;i<props.size();i++){
            double a=tau*i/props.size()+t*t*.00013;
            double r=t<340?1.45:1.55*Math.min(1,(560-t)/80.);
            Location at=anchor.clone().add(r*Math.cos(a),1.4+.45*Math.sin(a+t*.05),r*Math.sin(a));
            props.get(i).teleport(at);
            p.spawnParticle(t<340?Particle.SOUL:Particle.END_ROD,at,1,0,0,0,0);
        }
        if(t>=340&&t<=900){
            double y=.88*Math.min(1,Math.min((t-340)/100.,(900-t)/140.));
            Location at=anchor.clone().add(0,y,0);
            at.setYaw(p.getLocation().getYaw());at.setPitch(p.getLocation().getPitch());
            if(p.getLocation().distanceSquared(at)>.0001||t==900){
                moving=true;
                try{if(!p.teleport(at)){finish("§cAscension refusée. Aucun débit.",true);return;}}
                finally{moving=false;}
                p.setFallDistance(0);
            }
        }
        if(t==760){tone(Sound.BLOCK_BEACON_POWER_SELECT,1);p.sendTitle("§6✦ LE PACTE EST SCELLÉ ✦","§fInscris ton nom dans l’histoire de Larry SMP",10,90,20);}
        if(t==900){
            lights(-1);
            if(preview){finish("§aTest terminé, aucun débit.",true);return;}
            p.sendMessage("§eClic droit sur une place lumineuse. Tu as deux minutes. Valider le texte coûte "+money(price)+" Larry Coins.");
        }
    }
    private void hints(){
        World w=anchor.getWorld();
        for(int x=X-2;x<=X+2;x++)for(int z=Z-2;z<=Z+2;z++)for(int y=(int)Math.ceil(floorY);y<=Math.ceil(floorY)+2;y++){
            Block b=w.getBlockAt(x,y,z);
            for(BlockFace face:SIDES)if(slot(b,face)){
                guest.spawnParticle(Particle.END_ROD,b.getLocation().add(.5-.38*face.getModX(),.5,.5-.38*face.getModZ()),1,0,0,0,0);
                break;
            }
        }
    }
    private final Map<UUID,Confirm> edits=new HashMap<>();
    private final Map<UUID,Confirm> deletes=new HashMap<>();
    private final Set<Location> gates=new HashSet<>();
    private final Map<UUID,org.bukkit.inventory.Inventory> menus=new HashMap<>();
    private static final List<String> OPS=List.of("info","edit","remove","restore","test","stop","liste","prix","diagnostic");
    private boolean owner(Player p){return p.hasPermission("group.owner");}
    private String path(Block b){return "signs."+b.getWorld().getUID()+"_"+b.getX()+"_"+b.getY()+"_"+b.getZ();}
    private void gate(Block b){
        if(gates.add(b.getLocation())){
            getConfig().set("gates",gates.stream().map(l->l.getBlockX()+","+l.getBlockY()+","+l.getBlockZ()).toList());
            saveConfig();
        }
        if(b.getState() instanceof Sign s&&GATE.equals(tag(b))){
            for(Side side:Side.values())s.getSide(side).setLine(1,money(price));
            s.update(false,false);
        }
    }
    private void remember(Block b,String player){
        String k=path(b);
        getConfig().set(k+".name",player);
        getConfig().set(k+".price",price);
        getConfig().set(k+".date",java.time.LocalDate.now(java.time.ZoneId.of("America/Toronto")).toString());
        getConfig().set(k+".number",core.pactNumber(guest.getUniqueId()));
        getConfig().set(k+".removed",false);
        saveConfig();
    }
    private void archive(Player p,Block b){
        if(!(b.getState() instanceof Sign s))return;
        var cfg=getConfig();
        int n=cfg.getInt("last")+1;
        String k="archive."+n+".";
        cfg.set("last",n);cfg.set(k+"location",b.getLocation());cfg.set(k+"block",b.getBlockData().getAsString());
        cfg.set(k+"owner",tag(b));cfg.set(k+"wax",s.isWaxed());
        for(Side side:Side.values()){
            var f=s.getSide(side);
            cfg.set(k+side,Arrays.asList(f.getLines()));
            cfg.set(k+side+"glow",f.isGlowingText());
            cfg.set(k+side+"color",f.getColor().name());
        }
        cfg.set(path(b)+".removed",true);
        try{cfg.save(new java.io.File(getDataFolder(),"config.yml"));}
        catch(java.io.IOException ex){cfg.set(path(b)+".removed",false);p.sendMessage("§cSauvegarde impossible. Panneau conservé.");return;}
        b.setType(Material.AIR,false);
        p.sendMessage("§aPanneau retiré. Sauvegarde #"+n+".");
    }
    private void restore(Player p,String[] args){
        var cfg=getConfig();
        int n=args.length==2?Integer.parseInt(args[1]):cfg.getInt("last");
        String k="archive."+n+".";
        Location at=cfg.getLocation(k+"location");
        if(at==null||cfg.getBoolean(k+"done")){p.sendMessage("§cSauvegarde absente ou déjà restaurée.");return;}
        Block b=at.getBlock();
        var data=Bukkit.createBlockData(cfg.getString(k+"block"));
        if(!b.getType().isAir()||!data.isSupported(at)){p.sendMessage("§cPlace occupée ou support manquant.");return;}
        b.setBlockData(data,false);
        Sign s=(Sign)b.getState();
        for(Side side:Side.values()){
            var f=s.getSide(side);
            var lines=cfg.getStringList(k+side);
            for(int i=0;i<4;i++)f.setLine(i,lines.get(i));
            f.setGlowingText(cfg.getBoolean(k+side+"glow"));
            f.setColor(DyeColor.valueOf(cfg.getString(k+side+"color")));
        }
        s.setWaxed(cfg.getBoolean(k+"wax"));
        String id=cfg.getString(k+"owner","");
        if(!(id.isEmpty()?s.update(false,false):mark(s,id))){b.setType(Material.AIR,false);return;}
        if(GATE.equals(id))gate(b);
        cfg.set(k+"done",true);cfg.set(path(b)+".removed",false);saveConfig();
        p.sendMessage("§aPanneau #"+n+" restauré.");
    }
    private void menu(Player p){
        var inv=Bukkit.createInventory(null,9,"§4✦ §8Le Pacte • OWNER");
        Material[] icons={Material.BOOK,Material.FEATHER,Material.BARRIER,Material.CHEST,Material.NETHER_STAR,Material.REDSTONE_BLOCK,Material.PAPER,Material.GOLD_INGOT,Material.COMPASS};
        for(int i=0;i<9;i++){
            var stack=new org.bukkit.inventory.ItemStack(icons[i]);var meta=stack.getItemMeta();
            meta.setDisplayName("§6/rituel "+OPS.get(i));stack.setItemMeta(meta);inv.setItem(i,stack);
        }
        p.openInventory(inv);menus.put(p.getUniqueId(),inv);
    }
    @EventHandler public void menuClick(org.bukkit.event.inventory.InventoryClickEvent e){
        if(menus.get(e.getWhoClicked().getUniqueId())!=e.getView().getTopInventory())return;
        e.setCancelled(true);
        if(e.getWhoClicked() instanceof Player p&&e.getRawSlot()>=0&&e.getRawSlot()<9){
            String action=OPS.get(e.getRawSlot());
            Bukkit.getScheduler().runTask(this,()->{
                if(p.isOnline()&&owner(p)&&menus.get(p.getUniqueId())==p.getOpenInventory().getTopInventory()){
                    p.closeInventory();p.performCommand("larryrituel:rituel "+action);
                }
            });
        }
    }
    @EventHandler public void drag(org.bukkit.event.inventory.InventoryDragEvent e){
        if(menus.get(e.getWhoClicked().getUniqueId())==e.getView().getTopInventory())e.setCancelled(true);
    }
    @EventHandler public void closed(org.bukkit.event.inventory.InventoryCloseEvent e){menus.remove(e.getPlayer().getUniqueId(),e.getInventory());}
    private void help(Player p){
        p.sendMessage("§6✦ Le Pacte §f• "+money(price)+" Larry Coins\n§e/rituel annuler §7Quitter la file ou le rituel\n§e/rituel titre §7Activer ou masquer [Milliardaire]");
        if(core.isLpcAdmin(p))p.sendMessage("§e/admin rituel §7Entrée • §e/rituel centre §7Calibrer • §e/rituel diagnostic §7Places");
        if(owner(p))p.sendMessage("§6/rituel admin §7Menu • info, edit, remove en visant un panneau\n§6/rituel restore [numéro] §7Restaurer • liste [page]\n§6/rituel test §7Essai gratuit • stop • prix [montant]");
    }
    @Override public List<String> onTabComplete(CommandSender s,Command c,String alias,String[] args){
        if(!(s instanceof Player p)||args.length!=1)return List.of();
        Set<String> list=new LinkedHashSet<>(List.of("help","titre","annuler"));
        if(core.isLpcAdmin(p))list.addAll(List.of("centre","diagnostic","installer"));
        if(owner(p)){list.add("admin");list.addAll(OPS);}
        return list.stream().filter(a->a.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
    private boolean extra(Player p,String[] args){
        String cmd=args.length==0?"help":args[0].toLowerCase(Locale.ROOT);
        if(cmd.equals("help")){help(p);return true;}
        if(cmd.equals("annuler")&&queue.remove(p.getUniqueId())!=null){p.sendMessage("§eFile quittée.");return true;}
        if(cmd.equals("titre")){
            if(core.pactNumber(p.getUniqueId())==0)p.sendMessage("§cTermine le pacte pour débloquer ce titre.");
            else p.sendMessage(core.togglePact(p)?"§aAffichage du titre modifié.":"§cEnregistrement impossible.");
            return true;
        }
        if(!owner(p))return false;
        try{
            switch(cmd){
                case "admin" -> menu(p);
                case "test" -> {
                    if(guest!=null||!queue.isEmpty()||!world.equals(p.getWorld().getName()))p.sendMessage("§cSalle occupée ou mauvais monde.");
                    else start(p,p.getWorld(),true);
                }
                case "stop" -> {queue.clear();if(guest!=null)finish("§eRituel arrêté sans frais.",true);p.sendMessage("§eFile et rituel arrêtés.");}
                case "prix" -> {
                    if(args.length==1){p.sendMessage("§6"+money(price)+" LC • /rituel prix <montant>");break;}
                    long amount=Long.parseLong(args[1]);
                    if(amount<1||amount>10000000000L||guest!=null||!queue.isEmpty()){
                        p.sendMessage("§cPrix de 1 à 10 milliards en coins entiers, salle et file libres.");break;
                    }
                    confirmations.clear();price=amount;
                    getConfig().set("prix",price);saveConfig();
                    for(Location l:gates)if(l.isChunkLoaded())gate(l.getBlock());
                    p.sendMessage("§aPrix modifié • "+money(price)+" LC");
                }
                case "restore" -> restore(p,args);
                case "liste" -> {
                    var cfg=getConfig();var entries=cfg.getConfigurationSection("signs");
                    var names=new ArrayList<String>();
                    if(entries!=null)for(String k:entries.getKeys(false)){
                        String root="signs."+k+".";
                        if(!cfg.getBoolean(root+"removed")&&cfg.contains(root+"name"))
                            names.add("§6#"+cfg.getInt(root+"number")+" §f"+cfg.getString(root+"name")+" • "+cfg.getString(root+"date"));
                    }
                    int page=args.length==2?Math.max(1,Integer.parseInt(args[1])):1;
                    p.sendMessage("§6Panneaux actifs • "+names.size()+" • page "+page+" • file "+queue.size());
                    names.stream().skip((page-1L)*8).limit(8).forEach(p::sendMessage);
                }
                case "info","edit","remove" -> {
                    Block b=p.getTargetBlockExact(6);
                    if(b==null||!(b.getState() instanceof Sign s)||(!room(b.getLocation())&&tag(b).isEmpty())||TEMP.equals(tag(b))){
                        p.sendMessage("§cVise un panneau de la salle ou du rituel.");break;
                    }
                    String k=path(b)+".";
                    if(cmd.equals("remove")){
                        Confirm last=deletes.remove(p.getUniqueId());
                        if(last==null||!last.at().equals(b.getLocation())||System.nanoTime()-last.time()>10000000000L){
                            deletes.put(p.getUniqueId(),new Confirm(b.getLocation(),System.nanoTime()));
                            p.sendMessage("§eRépète /rituel remove sur le même panneau sous 10 s pour confirmer.");break;
                        }
                        archive(p,b);
                    }else if(cmd.equals("edit")){
                        if(GATE.equals(tag(b))||s.isWaxed()){p.sendMessage("§cEntrée ou panneau ciré.");break;}
                        edits.put(p.getUniqueId(),new Confirm(b.getLocation(),System.nanoTime()));
                        p.openSign(s,Side.FRONT);
                    }else{
                        var cfg=getConfig();
                        p.sendMessage("§6"+cfg.getString(k+"name",tag(b).isEmpty()?"Panneau ancien":tag(b))+" • #"+cfg.getString(k+"number","?")+" • "+cfg.getString(k+"date","date inconnue")+" • "+cfg.getString(k+"price","?")+" LC");
                    }
                }
                default -> {return false;}
            }
        }catch(NumberFormatException ex){p.sendMessage("§cEntre un nombre entier.");}
        return true;
    }
    private void victory(Player p,Block b){
        int number=core.pactNumber(p.getUniqueId());
        String msg=p.getName()+" a offert "+money(price)+" Larry Coins. Milliardaire #"+number+" de Larry SMP.";
        for(Player other:Bukkit.getOnlinePlayers()){
            other.sendMessage("§6✦ UNE NOUVELLE LÉGENDE ✦\n§f"+msg);
            other.playSound(other.getLocation(),Sound.UI_TOAST_CHALLENGE_COMPLETE,.45f,1f);
        }
        p.sendTitle("§6Succès • Le Pacte","§f/rituel titre pour masquer ton titre",8,70,15);
        Location at=b.getLocation().add(.5,.5,.5);
        for(int i=0;i<12;i++){
            int frame=i;
            Bukkit.getScheduler().runTaskLater(this,()->{
                for(int j=0;j<14;j++){
                    double a=j*2*Math.PI/14,r=(frame+1)*.06;
                    at.getWorld().spawnParticle(Particle.END_ROD,at.clone().add(r*Math.cos(a),r*Math.sin(a),0),1,0,0,0,0);
                }
                if(frame==11)at.getWorld().spawnParticle(Particle.FIREWORK,at,45,.4,.4,.4,.08);
            },i*2L);
        }
        String url=getConfig().getString("discord-webhook","");
        if(!url.matches("https://discord[.]com/api/webhooks/[0-9]+/[a-zA-Z0-9_-]+"))return;
        Bukkit.getScheduler().runTaskAsynchronously(this,()->{
            try{
                var client=java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build();
                var req=java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(java.time.Duration.ofSeconds(10))
                    .header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                    "{\"allowed_mentions\":{\"parse\":[]},\"content\":\"✦ Le Pacte • "+msg.replaceAll("[^A-Za-z0-9+_. #,-]","")+"\"}")).build();
                if(client.send(req,java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode()>=300)getLogger().warning("Annonce Discord refusée.");
            }catch(Exception ex){getLogger().warning("Annonce Discord indisponible.");}
        });
    }
}
